package dev.esscodes;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Side panel to the right of the bank menu: coins -> bags and back.
 *
 * Works like the Pyra Insights bank helper: clicks are pipelined (several bags in flight at once, set by the speed), every
 * bag is confirmed by watching the bags in your inventory, a stall slows the clicking down and retries, the bank is
 * reopened with /bank if it closes, and the panel shows rate and ETA.
 *
 * Make a bag:  left click the red wool (withdraw), right click the anvil (make).   Slots default to 21 / 40.
 * Deconvert:   left click the anvil (opens a bag), left click the green wool (deposit the coins).   Slot 23.
 * All slots are found automatically; the "Set ... slot" buttons override that.
 * If your bank menu isn't detected, a small "Bank helper" button appears above any chest menu: click it once in the bank.
 */
public final class BankHelper {
    private static final String[] SPEEDS = {"Safe", "Fast", "Turbo", "Max"};
    /** Delay between clicks (ms) and how many bags may be in flight at once, per speed. Same presets as Pyra Insights. */
    private static final double[] SPEED_GAP_MS = {150, 50, 20, 0};
    private static final int[] SPEED_WINDOW = {1, 3, 6, 12};
    private static final int MAX_RUNS = 5000, MAX_MISSES = 6, MAX_REOPENS = 3;
    private static final int DEF_WOOL = 21, DEF_DEPOSIT = 23, DEF_ANVIL = 40;

    private static int amount = 10;
    private static boolean running, deconverting, needDeposit;
    private static int total, confirmed, pairsSent, step, misses, reopens, waitTicks, wrongTicks, openTicks, lastSyncId = -1;
    private static int window, per;
    private static long startBags, seenBags, nextSendAt, lastChangeAt, sentAt, startedAt, settleUntil;
    private static double gapMs, minGapMs, rttMs;
    /** -1 off, 0 waiting for the wool slot click, 1 the anvil slot click, 2 the deconvert slot click. */
    private static int learning = -1;
    private static String status = "Ready";
    private static boolean statusGood;

    private BankHelper() {}

    // ------------------------------------------------------------------ menu geometry (vanilla chest layout)

    static int left(int sw) {
        return (sw - 176) / 2;
    }

    static int top(AbstractContainerScreen<?> cs, int sh) {
        int imgH = cs.getMenu() instanceof ChestMenu cm ? 114 + cm.getRowCount() * 18 : 166;
        return (sh - imgH) / 2;
    }

    private static int slotAt(AbstractContainerScreen<?> cs, int left, int top, double mx, double my) {
        List<Slot> slots = cs.getMenu().slots;
        for (int i = 0; i < slots.size(); i++) {
            int x = left + slots.get(i).x, y = top + slots.get(i).y;
            if (mx >= x && mx < x + 16 && my >= y && my < y + 16) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------ setup

    public static void register() {
        ScreenEvents.AFTER_INIT.register((mc, screen, sw, sh) -> {
            if (!(screen instanceof AbstractContainerScreen<?> cs)) return;
            int left = left(sw), top = top(cs, sh);
            int pw = 172, ph = 256;
            int px = Math.min(left + 176 + 6, sw - pw - 4);
            int py = Math.max(4, Math.min(top, sh - ph - 4));
            int ix = px + 8, iw = pw - 16, hw = (iw - 4) / 2;

            List<FlatButton> mine = new ArrayList<>();
            FlatButton all = new FlatButton(ix, py + 36, iw, 18, "All coins -> bags",
                    b -> start(bankCoins(cs) / Math.max(1, Config.get().coinsPerBag), false), false, true);
            mine.add(all);
            int q = (iw - 12) / 4;
            mine.add(new FlatButton(ix, py + 76, q, 16, "-10", b -> amount = Math.max(1, amount - 10)));
            mine.add(new FlatButton(ix + q + 4, py + 76, q, 16, "-1", b -> amount = Math.max(1, amount - 1)));
            mine.add(new FlatButton(ix + (q + 4) * 2, py + 76, q, 16, "+1", b -> amount++));
            mine.add(new FlatButton(ix + (q + 4) * 3, py + 76, q, 16, "+10", b -> amount += 10));
            mine.add(new FlatButton(ix, py + 98, hw, 18, "Make bags", b -> start(amount, false)));
            mine.add(new FlatButton(ix + hw + 4, py + 98, hw, 18, "Deconvert", b -> start(amount, true)));
            FlatButton decAll = new FlatButton(ix, py + 120, iw, 18, "Deconvert all", b -> start(bagsOnYou(cs), true));
            mine.add(decAll);

            List<FlatButton> speedBtns = new ArrayList<>();
            int sq = (iw - 9) / 4;
            for (int i = 0; i < SPEEDS.length; i++) {
                final int idx = i;
                FlatButton sb = new FlatButton(ix + i * (sq + 3), py + 154, sq, 15, SPEEDS[i], b -> {
                    Config.get().bankSpeed = idx;
                    Config.save();
                    for (int j = 0; j < speedBtns.size(); j++) speedBtns.get(j).setSelected(j == idx);
                }, i == speed(), false);
                speedBtns.add(sb);
                mine.add(sb);
            }
            FlatButton learnWool = new FlatButton(ix, py + 176, hw, 15, "Set wool slot", b -> {
                learning = 0;
                setStatus("Left click the red wool slot", false);
            });
            FlatButton learnAnvil = new FlatButton(ix + hw + 4, py + 176, hw, 15, "Set anvil slot", b -> {
                learning = 1;
                setStatus("Right click the anvil slot", false);
            });
            FlatButton learnDec = new FlatButton(ix, py + 192, iw - 40, 14, "Set deconvert slot", b -> {
                learning = 2;
                setStatus("Click the deconvert slot (use the button it needs)", false);
            });
            mine.add(learnWool);
            mine.add(learnAnvil);
            mine.add(learnDec);
            mine.add(new FlatButton(px + pw - 44, py + ph - 20, 36, 14, "Stop", b -> {
                learning = -1;
                if (running) stop("Stopped at " + confirmed + "/" + total);
                else setStatus("Stopped", false);
            }));

            FlatButton useAsBank = new FlatButton(left + 176 - 74, Math.max(2, top - 17), 74, 14, "Bank helper", b -> {
                Config.get().bankScreenTitle = cs.getTitle().getString();
                Config.save();
                setStatus("Ready", false);
            });

            Screens.getButtons(screen).addAll(mine);
            Screens.getButtons(screen).add(useAsBank);

            ScreenEvents.beforeRender(screen).register((s, g, mx, my, d) -> {
                boolean bank = isBank(cs);
                for (FlatButton b : mine) b.visible = bank;
                useAsBank.visible = !bank && cs.getMenu() instanceof ChestMenu && !AuctionTracker.isAuction(cs);
            });

            ScreenEvents.afterRender(screen).register((s, g, mx, my, d) -> {
                if (!isBank(cs)) return;
                Config c = Config.get();
                all.setMessage(Component.literal("All coins -> bags \u00b7 " + bankCoins(cs) / Math.max(1, c.coinsPerBag)));
                decAll.setMessage(Component.literal("Deconvert all \u00b7 " + bagsOnYou(cs)));
                learnWool.setMessage(Component.literal(learning == 0 ? "Click a slot..." : "Wool " + slotLabel(c.bankWoolSlot, c.bankWoolButton)));
                learnAnvil.setMessage(Component.literal(learning == 1 ? "Click a slot..." : "Anvil " + slotLabel(c.bankAnvilSlot, c.bankAnvilButton)));
                learnDec.setMessage(Component.literal(learning == 2 ? "Click a slot..." : "Deconvert " + slotLabel(c.bankDeconvertSlot, c.bankDeconvertButton)));
                draw(cs, g, px, py, pw, ph);
                for (FlatButton b : mine) b.render(g, mx, my, d);
                highlightSlots(cs, g, left, top, mx, my);
            });

            ScreenMouseEvents.allowMouseClick(screen).register((s, click) -> {
                if (learning < 0 || !isBank(cs)) return true;
                Minecraft m = Minecraft.getInstance();
                double mx = m.mouseHandler.xpos() * sw / m.getWindow().getScreenWidth();
                double my = m.mouseHandler.ypos() * sh / m.getWindow().getScreenHeight();
                int idx = slotAt(cs, left, top, mx, my);
                if (idx < 0) return true; // not on a slot: let our buttons work
                Config c = Config.get();
                int btn = click.button() == 1 ? 1 : 0; // remembers whether you left- or right-clicked it
                if (learning == 0) {
                    c.bankWoolSlot = idx;
                    c.bankWoolButton = btn;
                } else if (learning == 1) {
                    c.bankAnvilSlot = idx;
                    c.bankAnvilButton = btn;
                } else {
                    c.bankDeconvertSlot = idx;
                    c.bankDeconvertButton = btn;
                }
                Config.save();
                setStatus((learning == 0 ? "Wool" : learning == 1 ? "Anvil" : "Deconvert") + " slot set to #" + idx + (btn == 1 ? " (right click)" : " (left click)"), false);
                learning = -1;
                return false; // swallow the click so nothing happens on the server
            });
        });
    }

    private static int speed() {
        return Math.max(0, Math.min(SPEEDS.length - 1, Config.get().bankSpeed));
    }

    // ------------------------------------------------------------------ drawing

    private static void draw(AbstractContainerScreen<?> cs, GuiGraphics g, int px, int py, int pw, int ph) {
        Font f = Minecraft.getInstance().font;
        Config c = Config.get();
        Theme.box(g, px, py, pw, ph, Theme.PANEL_BORDER, Theme.BG_BOT);
        g.fillGradient(px + 2, py + 2, px + pw - 2, py + ph - 2, Theme.BG_TOP, Theme.BG_BOT);
        g.fill(px + 8, py + 9, px + 14, py + 15, Theme.ACCENT2);
        g.drawString(f, "Bank helper", px + 19, py + 8, Theme.TEXT);
        String per = c.coinsPerBag + "/bag";
        g.drawString(f, per, px + pw - 8 - f.width(per), py + 8, Theme.MUTED);
        g.drawString(f, "In bank " + String.format("%,d", bankCoins(cs)) + " \u00b7 on you " + bagsOnYou(cs) + " bags", px + 8, py + 22, Theme.MUTED);

        g.drawString(f, "AMOUNT", px + 8, py + 62, Theme.MUTED);
        String amt = amount + " bags = " + String.format("%,d", (long) amount * c.coinsPerBag);
        g.drawString(f, amt, px + pw - 8 - f.width(amt), py + 62, Theme.ACCENT2);

        g.drawString(f, "SPEED", px + 8, py + 143, Theme.MUTED);
        g.drawString(f, "SLOTS", px + 8, py + 166, Theme.MUTED);
        int bw = pw - 16;
        if (running && total > 0) {
            String line = confirmed + "/" + total + " \u00b7 " + String.format(Locale.ROOT, "%.1f", rate()) + "/s" + (eta() >= 0 ? " \u00b7 ETA " + eta() + "s" : "");
            g.drawString(f, line, px + 8, py + ph - 38, Theme.TEXT);
            g.fill(px + 8, py + ph - 26, px + 8 + bw, py + ph - 24, Theme.TRACK);
            g.fill(px + 8, py + ph - 26, px + 8 + bw * confirmed / total, py + ph - 24, Theme.ACCENT);
        }
        int col = running || learning >= 0 ? Theme.ACCENT2 : statusGood ? Theme.GREEN : Theme.MUTED;
        g.drawString(f, f.plainSubstrByWidth(status, pw - 16 - 44), px + 8, py + ph - 17, col);
    }

    /** Outlines the configured slots, and the hovered slot while picking one. */
    private static void highlightSlots(AbstractContainerScreen<?> cs, GuiGraphics g, int left, int top, int mx, int my) {
        Config c = Config.get();
        List<Slot> slots = cs.getMenu().slots;
        if (learning >= 0) {
            int i = slotAt(cs, left, top, mx, my);
            if (i >= 0) outline(g, left + slots.get(i).x, top + slots.get(i).y, Theme.ACCENT2);
            return;
        }
        int wool = woolSlot(cs), anvil = anvilSlot(cs);
        if (wool >= 0) outline(g, left + slots.get(wool).x, top + slots.get(wool).y, Theme.a(Theme.GREEN, 0xAA));
        if (anvil >= 0) outline(g, left + slots.get(anvil).x, top + slots.get(anvil).y, Theme.a(Theme.GREEN, 0xAA));
        int dep = depositSlot(cs);
        if (dep >= 0) outline(g, left + slots.get(dep).x, top + slots.get(dep).y, Theme.a(Theme.GREEN, 0xAA));
        if (c.bankDeconvertSlot >= 0 && c.bankDeconvertSlot < slots.size())
            outline(g, left + slots.get(c.bankDeconvertSlot).x, top + slots.get(c.bankDeconvertSlot).y, Theme.a(Theme.ACCENT, 0xAA));
    }

    private static void outline(GuiGraphics g, int x, int y, int col) {
        g.fill(x - 1, y - 1, x + 17, y, col);
        g.fill(x - 1, y + 16, x + 17, y + 17, col);
        g.fill(x - 1, y, x, y + 16, col);
        g.fill(x + 16, y, x + 17, y + 16, col);
    }

    // ------------------------------------------------------------------ status helpers

    private static void setStatus(String msg, boolean good) {
        status = msg;
        statusGood = good;
    }

    public static boolean busy() {
        return running;
    }

    /** Bags per second since the run started. */
    public static double rate() {
        double secs = (System.currentTimeMillis() - startedAt) / 1000.0;
        return secs <= 0 || confirmed <= 0 ? 0 : confirmed / secs;
    }

    /** Seconds left at the current rate, -1 if not known yet. */
    public static int eta() {
        double r = rate();
        return r <= 0 ? -1 : (int) Math.ceil((total - confirmed) / r);
    }

    public static void stop(String why) {
        running = false;
        setStatus(why, false);
    }

    private static void finish(String why, boolean good) {
        running = false;
        setStatus(why, good);
    }

    // ------------------------------------------------------------------ actions

    private static void start(long n, boolean dec) {
        learning = -1;
        Minecraft mc = Minecraft.getInstance();
        if (running || !(mc.screen instanceof AbstractContainerScreen<?> cs) || mc.player == null) return;
        Config c = Config.get();
        per = Math.max(1, c.coinsPerBag);
        long have = bagsOnYou(cs);
        if (dec) n = Math.min(n, have);
        if (n <= 0) {
            setStatus(dec ? "No bags on you" : "Nothing to convert", false);
            return;
        }
        String cmd = dec ? c.bankDeconvertCommand : c.bankMakeCommand;
        if (cmd != null && !cmd.isBlank()) { // command mode: one command for the whole amount
            cmd = cmd.replace("{bags}", String.valueOf(n)).replace("{coins}", String.valueOf(n * per)).trim();
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            mc.player.connection.sendCommand(cmd);
            setStatus("Sent /" + cmd, true);
            return;
        }
        if (woolSlot(cs) < 0 || anvilSlot(cs) < 0 || (dec && depositSlot(cs) < 0)) {
            setStatus("Can't find the " + (woolSlot(cs) < 0 ? "red wool" : anvilSlot(cs) < 0 ? "anvil" : "green wool") + " (use Set slot)", false);
            return;
        }
        deconverting = dec;
        total = (int) Math.min(n, MAX_RUNS);
        confirmed = 0;
        pairsSent = 0;
        step = 0;
        misses = 0;
        reopens = 0;
        waitTicks = 0;
        wrongTicks = 0;
        openTicks = 0;
        lastSyncId = cs.getMenu().containerId;
        needDeposit = false;
        startBags = seenBags = have;
        window = SPEED_WINDOW[speed()];
        gapMs = minGapMs = SPEED_GAP_MS[speed()];
        rttMs = 0;
        long now = System.currentTimeMillis();
        startedAt = lastChangeAt = nextSendAt = now;
        sentAt = 0;
        settleUntil = 0;
        running = true;
        setStatus((dec ? "Deconverting " : "Making ") + total + (total == 1 ? " bag" : " bags"), false);
    }

    public static void tick(Minecraft mc) {
        if (!running) return;
        if (mc.player == null || mc.gameMode == null) {
            finish("Stopped (left the world) at " + confirmed + "/" + total, false);
            return;
        }
        long now = System.currentTimeMillis();
        Config c = Config.get();

        // the bank closed (or hasn't opened yet): wait for it, reopen it with /bank, or give up
        if (!(mc.screen instanceof AbstractContainerScreen<?> cs) || !isBank(cs)) {
            if (waitTicks > 0) {
                if (--waitTicks == 0) finish("Bank didn't open (" + confirmed + "/" + total + ")", false);
                return;
            }
            if (mc.screen == null && c.bankAutoReopen && reopens < MAX_REOPENS) {
                reopens++;
                pairsSent = confirmed;
                step = 0;
                sentAt = 0;
                waitTicks = 40;
                mc.player.connection.sendCommand("bank");
                setStatus("Reopening bank (" + reopens + "/" + MAX_REOPENS + ")", false);
                return;
            }
            finish("Stopped (bank closed) at " + confirmed + "/" + total, false);
            return;
        }
        waitTicks = 0;

        // a fresh menu (reopened): give it a few ticks to fill, then carry on from what is confirmed
        if (cs.getMenu().containerId != lastSyncId) {
            lastSyncId = cs.getMenu().containerId;
            openTicks = 0;
            pairsSent = confirmed;
            step = 0;
            sentAt = 0;
        }
        if (openTicks < 4) {
            openTicks++;
            return;
        }
        int wool = woolSlot(cs), anvil = anvilSlot(cs), dep = depositSlot(cs);
        if (wool < 0 || anvil < 0 || (deconverting && dep < 0)) {
            if (++wrongTicks >= 20) finish("Can't find the bank buttons (use Set slot)", false);
            return;
        }
        wrongTicks = 0;

        observe(bagsOnYou(cs), now);

        // all bags confirmed: put back any coins left loose, let the last click land, then finish
        if (confirmed >= total && step == 0) {
            if (needDeposit) {
                needDeposit = false;
                if (dep >= 0) click(mc, cs, dep, 0);
                settleUntil = now + 250;
                return;
            }
            if (now >= settleUntil) complete(now);
            return;
        }

        // nothing confirmed for a while: slow down, resync from what is confirmed, retry
        int inFlight = pairsSent - confirmed;
        long timeout = (long) Math.max(450, 220 + rttMs * 3);
        if (inFlight > 0 && now - lastChangeAt > timeout) {
            misses++;
            needDeposit = true;
            pairsSent = confirmed;
            step = 0;
            sentAt = 0;
            lastChangeAt = now;
            minGapMs = Math.min(400, Math.max(Math.max(minGapMs, 40), gapMs) * 1.5);
            gapMs = Math.max(gapMs, minGapMs);
            window = Math.max(1, window / 2);
            nextSendAt = now + 60;
            if (misses >= MAX_MISSES) {
                finish(deconverting
                        ? "No bags opened at " + confirmed + "/" + total + ": check the bag name in Settings"
                        : "No bags came out at " + confirmed + "/" + total + ": bank empty, inventory full, or check the bag name in Settings", false);
                return;
            }
        }

        // send as many clicks as the gap and the window allow
        int guard = 0;
        while (guard++ < 32 && now >= nextSendAt && (step == 1 || (pairsSent < total && pairsSent - confirmed < window))) {
            if (pairsSent - confirmed <= 0 && step == 0) {
                lastChangeAt = now;
                sentAt = now;
            }
            if (step == 0) {
                pairsSent++;
                if (deconverting) click(mc, cs, deconvertSlot(cs, anvil), c.bankDeconvertSlot >= 0 ? c.bankDeconvertButton : 0);
                else click(mc, cs, wool, c.bankWoolButton);
                step = 1;
            } else {
                if (deconverting) click(mc, cs, dep, 0);
                else click(mc, cs, anvil, c.bankAnvilButton);
                step = 0;
            }
            settleUntil = now + 150;
            nextSendAt = now + (long) gapMs;
        }
        setStatus((deconverting ? "Deconverting " : "Making ") + confirmed + "/" + total + (misses > 0 ? " (slowed)" : ""), false);
    }

    /** Reads the bag count: every change confirms bags and measures how long the server takes to answer. */
    private static void observe(long bags, long now) {
        if (bags != seenBags) {
            seenBags = bags;
            lastChangeAt = now;
            misses = 0;
            if (sentAt > 0) {
                double rtt = now - sentAt;
                rttMs = rttMs <= 0 ? rtt : rttMs * 0.7 + rtt * 0.3;
                sentAt = pairsSent - confirmed > 0 ? now : 0;
            }
        }
        long moved = deconverting ? startBags - bags : bags - startBags;
        confirmed = (int) Math.max(confirmed, Math.min(total, Math.max(0, moved)));
    }

    private static void complete(long now) {
        double secs = Math.max(0.1, (now - startedAt) / 1000.0);
        finish(String.format(Locale.ROOT, "Done: %s %d %s (%,d coins) in %.1fs", deconverting ? "deconverted" : "made", confirmed,
                confirmed == 1 ? "bag" : "bags", (long) confirmed * per, secs), true);
    }

    private static void click(Minecraft mc, AbstractContainerScreen<?> cs, int slot, int button) {
        mc.gameMode.handleInventoryMouseClick(cs.getMenu().containerId, slot, button, ClickType.PICKUP, mc.player);
    }

    private static String slotLabel(int slot, int button) {
        return slot < 0 ? "auto" : "#" + slot + (button == 1 ? " R" : " L");
    }

    private static boolean isWool(ItemStack st) {
        return !st.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getPath().endsWith("_wool");
    }

    private static boolean inBank(AbstractContainerScreen<?> cs, int slot) {
        return slot >= 0 && slot < cs.getMenu().slots.size() && !(cs.getMenu().slots.get(slot).container instanceof Inventory);
    }

    /** Withdraw (left click): the slot you set, else the red wool, else slot 21 if it holds wool. */
    private static int woolSlot(AbstractContainerScreen<?> cs) {
        int s = Config.get().bankWoolSlot;
        if (s >= 0 && s < cs.getMenu().slots.size()) return s;
        int f = find(cs, Items.RED_WOOL);
        return f >= 0 ? f : inBank(cs, DEF_WOOL) && isWool(cs.getMenu().slots.get(DEF_WOOL).getItem()) ? DEF_WOOL : -1;
    }

    /** Make (right click) / open a bag (left click): the slot you set, else the anvil, else slot 40 if it holds something. */
    private static int anvilSlot(AbstractContainerScreen<?> cs) {
        int s = Config.get().bankAnvilSlot;
        if (s >= 0 && s < cs.getMenu().slots.size()) return s;
        int f = find(cs, Items.ANVIL);
        return f >= 0 ? f : inBank(cs, DEF_ANVIL) && !cs.getMenu().slots.get(DEF_ANVIL).getItem().isEmpty() ? DEF_ANVIL : -1;
    }

    /** Deposit coins back into the bank: the green wool (slot 23 by default). */
    private static int depositSlot(AbstractContainerScreen<?> cs) {
        if (inBank(cs, DEF_DEPOSIT) && isWool(cs.getMenu().slots.get(DEF_DEPOSIT).getItem())) return DEF_DEPOSIT;
        int f = find(cs, Items.LIME_WOOL);
        return f >= 0 ? f : find(cs, Items.GREEN_WOOL);
    }

    /** The slot that opens a bag: one you set for deconverting, otherwise the anvil. */
    private static int deconvertSlot(AbstractContainerScreen<?> cs, int anvil) {
        int s = Config.get().bankDeconvertSlot;
        return s >= 0 && s < cs.getMenu().slots.size() ? s : anvil;
    }

    private static int find(AbstractContainerScreen<?> cs, net.minecraft.world.item.Item item) {
        List<Slot> slots = cs.getMenu().slots;
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).container instanceof Inventory) continue;
            if (slots.get(i).getItem().is(item)) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------ reading the menu

    static boolean isBank(AbstractContainerScreen<?> cs) {
        Config c = Config.get();
        String title = cs.getTitle().getString();
        if (!c.bankScreenTitle.isBlank() && title.equals(c.bankScreenTitle)) return true;
        String t = c.bankTitle.toLowerCase(Locale.ROOT);
        return !t.isBlank() && title.toLowerCase(Locale.ROOT).contains(t);
    }

    private static String coinsKey;
    private static Pattern coinsPattern;

    /** Coins in the bank, read from the bank menu's item names / lore. Falls back to your tracked balance. */
    private static long bankCoins(AbstractContainerScreen<?> cs) {
        String rx = Config.get().bankCoinsRegex;
        if (!rx.equals(coinsKey)) {
            coinsKey = rx;
            try {
                coinsPattern = Pattern.compile(rx);
            } catch (Exception e) {
                coinsPattern = null;
            }
        }
        long best = -1;
        if (coinsPattern != null) {
            for (Slot slot : cs.getMenu().slots) {
                if (slot.container instanceof Inventory) continue;
                ItemStack st = slot.getItem();
                if (st.isEmpty()) continue;
                List<String> lines = new ArrayList<>();
                lines.add(st.getHoverName().getString());
                ItemLore l = st.get(DataComponents.LORE);
                if (l != null) for (Component c : l.lines()) lines.add(c.getString());
                for (String s : lines) {
                    Matcher m = coinsPattern.matcher(s);
                    while (m.find()) {
                        try {
                            best = Math.max(best, Long.parseLong(m.group(1).replace(",", "")));
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        }
        if (best < 0 && BalanceTracker.hasData()) best = (long) BalanceTracker.current();
        return Math.max(0, best);
    }

    private static int bagsOnYou(AbstractContainerScreen<?> cs) {
        String want = Config.get().bagName.toLowerCase(Locale.ROOT);
        if (want.isBlank()) return 0;
        int n = 0;
        for (Slot slot : cs.getMenu().slots) {
            if (!(slot.container instanceof Inventory)) continue;
            ItemStack st = slot.getItem();
            if (!st.isEmpty() && st.getHoverName().getString().toLowerCase(Locale.ROOT).contains(want)) n += st.getCount();
        }
        return n;
    }
}
