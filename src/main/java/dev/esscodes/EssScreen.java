package dev.esscodes;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** The main panel. Themed layout with a sidebar. Opened with Right Shift by default. */
public class EssScreen extends Screen {
    private enum Tab {
        OVERVIEW("Overview", "Overview"),
        COMBO("Combo", "Combo tracker"),
        TEAM("Team", "Team"),
        AUCTIONS("Auctions", "Auction House"),
        DISCORD("Discord", "Discord"),
        SETTINGS("Settings", "Settings");

        final String label, title;

        Tab(String label, String title) {
            this.label = label;
            this.title = title;
        }
    }

    private record Label(String text, int x, int y, int color) {}

    private static final String[] RANGE_LABELS = {"1H", "6H", "24H", "7D", "30D", "ALL"};
    private static final long[] RANGE_MS = {3_600_000L, 6 * 3_600_000L, 86_400_000L, 7 * 86_400_000L, 30 * 86_400_000L, Long.MAX_VALUE};
    private static final String[] SORTS = {"Popular", "Cheapest", "Priciest", "Rising", "Newest"};
    private static final String[] PAGES = {"General", "Themes", "Auctions & Bank", "Team"};
    private static final int SB = 104;
    private static final int ROW = 22;

    private static Tab tab = Tab.OVERVIEW;
    private static int rangeIdx = 2, teamRange = 2, sortIdx, page, ahScroll;
    private static boolean watchOnly;
    private static String ahSearch = "";
    private static String ahSelected;

    // Caches: the graphs and lists are rebuilt about once a second instead of every frame (this was the FPS drop).
    private static double[] ovVals, tmVals, spVals;
    private static long ovAt, ovT0, ovT1, tmAt, tmT0, tmT1, spAt;
    private static int ovKey = -1, tmKey = -1;
    private static double tmTotal, tmDiff, shownBal = -1, shownTeam = -1;
    private static List<AuctionTracker.Stats> ahRows = List.of();
    private static String ahKey = "";
    private static long ahAt, dtAt;
    private static AuctionTracker.Stats dtStats;
    private static List<AuctionTracker.Sale> dtSales = List.of(), dtLive = List.of();

    private boolean editingToken;
    private EditBox codeInput, teamInput;
    private final List<Label> labels = new ArrayList<>();

    private int x0, y0, w, h;   // panel
    private int cx, cy, cw, ch; // content area
    private int mouseX, mouseY;

    public EssScreen() {
        super(Component.literal("Ess Codes"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        Config.save();
        super.removed();
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        labels.clear();
        ahAt = 0;
        dtAt = 0;
        tmKey = -1;
        w = Math.min(width - 12, 820);
        h = Math.min(height - 12, 470);
        x0 = (width - w) / 2;
        y0 = (height - h) / 2;
        cx = x0 + SB + 22;
        cy = y0 + 10;
        cw = x0 + w - 12 - cx;
        ch = h - 20;

        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            final Tab t = tabs[i];
            addRenderableWidget(FlatButton.ghost(x0 + 10, tabY(i), SB, 20, b -> {
                tab = t;
                editingToken = false;
                ahScroll = 0;
                rebuildWidgets();
            }, t == tab));
        }
        addRenderableWidget(new FlatButton(x0 + w - 30, cy + 2, 18, 18, "x", b -> onClose()));

        switch (tab) {
            case OVERVIEW -> initOverview();
            case COMBO -> initCombo();
            case TEAM -> initTeam();
            case AUCTIONS -> initAuctions();
            case DISCORD -> initDiscord();
            case SETTINGS -> initSettings();
        }
    }

    private int tabY(int i) {
        return y0 + 50 + i * 24;
    }

    private int top() {
        return cy + 30;
    }

    // ------------------------------------------------------------------ widget helpers

    private EditBox edit(int x, int y, int bw, String value, int max, Consumer<String> onChange) {
        EditBox e = new EditBox(font, x, y, bw, 16, Component.empty());
        e.setMaxLength(max);
        e.setValue(value == null ? "" : value);
        e.setResponder(onChange);
        addRenderableWidget(e);
        return e;
    }

    private EditBox labeled(String label, int x, int y, int bw, String value, int max, Consumer<String> onChange) {
        labels.add(new Label(label, x, y, Theme.MUTED));
        return edit(x, y + 11, bw, value, max, onChange);
    }

    private void numField(String label, int x, int y, int bw, int value, int min, IntConsumer set) {
        labeled(label, x, y, bw, String.valueOf(value), 9, v -> {
            try {
                set.accept(Math.max(min, Integer.parseInt(v.trim())));
            } catch (Exception ignored) {
            }
        });
    }

    private void toggle(int x, int y, int bw, String name, Supplier<Boolean> get, Consumer<Boolean> set) {
        FlatButton[] ref = new FlatButton[1];
        ref[0] = new FlatButton(x, y, bw, 18, name + ": " + (get.get() ? "ON" : "OFF"), b -> {
            set.accept(!get.get());
            ref[0].setMessage(Component.literal(name + ": " + (get.get() ? "ON" : "OFF")));
            ref[0].setSelected(get.get());
        }, get.get(), false);
        addRenderableWidget(ref[0]);
    }

    private void rangeButtons(int right, int y, int sel, IntConsumer pick) {
        int bx = right;
        for (int i = RANGE_LABELS.length - 1; i >= 0; i--) {
            final int idx = i;
            int bw = font.width(RANGE_LABELS[i]) + 12;
            bx -= bw;
            addRenderableWidget(new FlatButton(bx, y, bw, 15, RANGE_LABELS[i], b -> pick.accept(idx), i == sel, false));
            bx -= 3;
        }
    }

    private static String join(List<String> l) {
        return String.join(", ", l);
    }

    private static List<String> split(String s) {
        List<String> out = new ArrayList<>();
        for (String p : s.split(",")) {
            String t = p.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    // ------------------------------------------------------------------ tab: overview

    private int graphX, graphY, graphW, graphH;

    private void initOverview() {
        int hy = top();
        graphX = cx;
        graphY = hy + 124;
        graphW = cw;
        graphH = Math.max(80, cy + ch - graphY);
        addRenderableWidget(new FlatButton(cx + cw - 26, hy + 6, 18, 16, "R", b -> BalanceTracker.refreshNow()));
        rangeButtons(graphX + graphW - 8, graphY + 6, rangeIdx, i -> {
            rangeIdx = i;
            rebuildWidgets();
        });
    }

    private void renderOverview(GuiGraphics g) {
        int hy = top();

        // balance card
        Theme.card(g, cx, hy, cw, 64);
        g.drawString(font, "YOUR BALANCE", cx + 14, hy + 8, Theme.MUTED);
        if (BalanceTracker.hasData()) shownBal = ease(shownBal, BalanceTracker.current());
        String bal = BalanceTracker.hasData() ? BalanceTracker.money(shownBal) : "--";
        big(g, bal, cx + 14, hy + 22, 2.6f, 0xFFFFFFFF);
        int bw = (int) (font.width(bal) * 2.6f);
        double pct = BalanceTracker.pct24h();
        int px = pillAt(g, (pct >= 0 ? "+" : "") + String.format("%.1f%%", pct), cx + 14 + bw + 16, hy + 27, pct >= 0 ? Theme.GREEN : Theme.RED);
        g.drawString(font, "24h", px + 6, hy + 31, Theme.MUTED);
        Theme.hGradient(g, cx + 8, hy + 60, cw - 16, 1, Theme.ACCENT, Theme.a(Theme.ACCENT, 0));

        // goal ring
        double goal = Config.get().goal;
        double frac = goal > 0 && BalanceTracker.hasData() ? Math.max(0, Math.min(1, BalanceTracker.current() / goal)) : 0;
        String fp = (int) Math.round(frac * 100) + "%";
        int ringX = cx + cw - 64;
        ring(g, ringX, hy + 32, 20, frac);
        g.drawString(font, fp, ringX - font.width(fp) / 2, hy + 28, Theme.TEXT);
        g.fill(ringX - 100, hy + 22, ringX - 95, hy + 27, Theme.ACCENT2);
        g.drawString(font, "Goal", ringX - 90, hy + 20, Theme.TEXT);
        g.drawString(font, BalanceTracker.compact(goal), ringX - 90, hy + 34, Theme.MUTED);

        // stat cards
        int gap = 8;
        int sw = (cw - gap * 3) / 4;
        int sy = hy + 72;
        statCard(g, cx, sy, sw, "Today", BalanceTracker.signed(BalanceTracker.today()), BalanceTracker.today());
        statCard(g, cx + (sw + gap), sy, sw, "Session", BalanceTracker.signed(BalanceTracker.session()), BalanceTracker.session());
        statCard(g, cx + (sw + gap) * 2, sy, sw, "Last hour", BalanceTracker.signed(BalanceTracker.lastHour()) + "/h", BalanceTracker.lastHour());

        int gx = cx + (sw + gap) * 3;
        Theme.card(g, gx, sy, sw, 44);
        double perHour = BalanceTracker.lastHour();
        String pace;
        if (perHour > 0 && BalanceTracker.hasData() && goal > BalanceTracker.current()) {
            double hours = (goal - BalanceTracker.current()) / perHour;
            pace = hours < 48 ? String.format("~%.1fh", hours) : String.format("~%.1fd", hours / 24.0);
        } else {
            pace = "no pace yet";
        }
        g.drawString(font, "Goal \u00b7 " + pace, gx + 8, sy + 8, Theme.MUTED);
        g.drawString(font, fp, gx + sw - 8 - font.width(fp), sy + 8, Theme.ACCENT2);
        g.fill(gx + 8, sy + 28, gx + sw - 8, sy + 34, Theme.TRACK);
        Theme.hGradient(g, gx + 8, sy + 28, (int) ((sw - 16) * frac), 6, Theme.ACCENT, Theme.ACCENT2);

        // graph
        Theme.card(g, graphX, graphY, graphW, graphH);
        g.drawString(font, "Balance history", graphX + 12, graphY + 10, Theme.TEXT);
        int gx2 = graphX + 12, gy2 = graphY + 30, gw2 = graphW - 24, gh2 = graphH - 38;
        long now = System.currentTimeMillis();
        int key = rangeIdx * 100000 + gw2;
        if (key != ovKey || now - ovAt > 1000) {
            ovKey = key;
            ovAt = now;
            ovVals = null;
            long span = RANGE_MS[rangeIdx];
            List<BalanceTracker.Point> pts = BalanceTracker.range(span == Long.MAX_VALUE ? 0 : now - span);
            if (pts.size() >= 2) {
                ovT0 = pts.get(0).t;
                ovT1 = now;
                ovVals = new double[Math.max(10, gw2 - 56)];
                for (int c = 0; c < ovVals.length; c++) ovVals[c] = lerp(pts, ovT0 + (now - ovT0) * c / Math.max(1, ovVals.length - 1));
                smooth(ovVals);
            }
        }
        if (ovVals == null) {
            String msg = Config.get().balEnabled ? "Waiting for balance data (needs a /bal reply)..." : "Balance tracking is off (Settings)";
            g.drawString(font, msg, gx2 + (gw2 - font.width(msg)) / 2, gy2 + gh2 / 2, Theme.MUTED);
            return;
        }
        graph(g, gx2, gy2, gh2, ovT0, ovT1, ovVals);
    }

    /** Smoothly slides a shown number toward its real value. */
    private static double ease(double shown, double target) {
        if (shown < 0 || Math.abs(target - shown) < 0.5) return target;
        return shown + (target - shown) * 0.12;
    }

    private void statCard(GuiGraphics g, int x, int y, int bw, String title, String value, double v) {
        Theme.card(g, x, y, bw, 44);
        g.drawString(font, title, x + 8, y + 8, Theme.MUTED);
        g.drawString(font, value, x + 8, y + 26, v >= 0 ? Theme.GREEN : Theme.RED);
    }

    /** Value at time t as a straight line between the two readings around it (the graph uses this, so it reads as a line, not stairs). */
    private static double lerp(List<BalanceTracker.Point> pts, long t) {
        if (pts.isEmpty()) return 0;
        int lo = 0, hi = pts.size() - 1, ans = -1;
        while (lo <= hi) {
            int m = (lo + hi) >>> 1;
            if (pts.get(m).t <= t) {
                ans = m;
                lo = m + 1;
            } else hi = m - 1;
        }
        if (ans < 0) return pts.get(0).v;
        if (ans >= pts.size() - 1) return pts.get(ans).v;
        BalanceTracker.Point a = pts.get(ans), b = pts.get(ans + 1);
        if (b.t <= a.t) return a.v;
        return a.v + (b.v - a.v) * (double) (t - a.t) / (b.t - a.t);
    }

    /** Light moving average so the line has no kinks. The newest value is left exactly as it is. */
    private static void smooth(double[] v) {
        if (v.length < 8) return;
        double[] o = v.clone();
        int r = 3;
        for (int i = 0; i < v.length; i++) {
            double s = 0;
            int n = 0;
            for (int j = Math.max(0, i - r); j <= Math.min(v.length - 1, i + r); j++) {
                s += o[j];
                n++;
            }
            v[i] = s / n;
        }
        v[v.length - 1] = o[o.length - 1];
    }

    private static double at(List<BalanceTracker.Point> pts, long t) {
        if (pts.isEmpty()) return 0;
        int lo = 0, hi = pts.size() - 1, ans = 0;
        while (lo <= hi) {
            int m = (lo + hi) >>> 1;
            if (pts.get(m).t <= t) {
                ans = m;
                lo = m + 1;
            } else hi = m - 1;
        }
        return pts.get(ans).v;
    }

    /** Area chart with hover readout. vals has one value per pixel column. */
    private void graph(GuiGraphics g, int gx, int gy, int gh, long t0, long t1, double[] vals) {
        int plotW = vals.length, plotH = Math.max(20, gh - 14);
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (double v : vals) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        if (max - min < 1) {
            max += 1;
            min -= 1;
        }
        double pad = (max - min) * 0.08;
        min -= pad;
        max += pad;

        for (int i = 0; i < 4; i++) {
            int yy = gy + (plotH - 1) * i / 3;
            g.fill(gx, yy, gx + plotW, yy + 1, 0x18FFFFFF);
            g.drawString(font, BalanceTracker.compact(max - (max - min) * i / 3.0), gx + plotW + 6, yy - 4, Theme.MUTED);
        }

        int line = Theme.mix(Theme.ACCENT, Theme.ACCENT2, 0.4);
        // Draw in chunks of a few pixels (max ~160 chunks). Hundreds of 1px rectangles per frame was what tanked the FPS.
        int step = Math.max(2, (plotW + 159) / 160);
        int prev = -1;
        for (int c = 0; c < plotW; c += step) {
            int cw2 = Math.min(step, plotW - c);
            int yy = gy + (int) ((max - vals[c]) / (max - min) * (plotH - 1));
            g.fillGradient(gx + c, yy, gx + c + cw2, gy + plotH, Theme.a(Theme.ACCENT, 0x80), Theme.a(Theme.ACCENT, 0x06));
            int a = prev < 0 ? yy : Math.min(yy, prev), b = prev < 0 ? yy : Math.max(yy, prev);
            g.fill(gx + c, a, gx + c + cw2, b + 2, line);
            prev = yy;
        }
        prev = gy + (int) ((max - vals[plotW - 1]) / (max - min) * (plotH - 1));

        // current value pill
        String cur = BalanceTracker.compact(vals[plotW - 1]);
        int pw = font.width(cur) + 8;
        int py = Math.max(gy, Math.min(gy + plotH - 12, prev - 6));
        g.fill(gx + plotW + 2, py, gx + plotW + 2 + pw, py + 12, Theme.ACCENT2);
        g.drawString(font, cur, gx + plotW + 6, py + 2, 0xFF1A1208);
        g.fill(gx + plotW - 2, prev - 2, gx + plotW + 2, prev + 2, Theme.ACCENT2);

        // time labels
        SimpleDateFormat fmt = new SimpleDateFormat(t1 - t0 > 86_400_000L ? "MMM dd HH:mm" : "HH:mm");
        for (int i = 0; i < 4; i++) {
            String s = fmt.format(new Date(t0 + (t1 - t0) * i / 3));
            g.drawString(font, s, gx + (plotW - font.width(s)) * i / 3, gy + plotH + 4, Theme.MUTED);
        }

        // hover readout
        if (mouseX >= gx && mouseX < gx + plotW && mouseY >= gy && mouseY < gy + plotH) {
            int c = mouseX - gx;
            int yy = gy + (int) ((max - vals[c]) / (max - min) * (plotH - 1));
            g.fill(mouseX, gy, mouseX + 1, gy + plotH, 0x44FFFFFF);
            g.fill(mouseX - 2, yy - 2, mouseX + 3, yy + 3, 0xFFFFFFFF);
            String tip = BalanceTracker.money(vals[c]);
            String ts = fmt.format(new Date(t0 + (t1 - t0) * c / Math.max(1, plotW - 1)));
            int tw = Math.max(font.width(tip), font.width(ts)) + 10;
            int tx = Math.min(mouseX + 6, gx + plotW - tw);
            int ty = Math.max(gy, yy - 30);
            Theme.box(g, tx, ty, tw, 24, Theme.ACCENT, Theme.mix(Theme.BG_BOT, 0xFF000000, 0.3));
            g.drawString(font, tip, tx + 5, ty + 3, 0xFFFFFFFF);
            g.drawString(font, ts, tx + 5, ty + 13, Theme.MUTED);
        }
    }

    // ------------------------------------------------------------------ tab: combo

    private void initCombo() {
        addRenderableWidget(new FlatButton(cx + cw - 140, cy + 2, 100, 18, "Reset stats", b -> ComboTracker.resetBest()));
    }

    private void renderCombo(GuiGraphics g) {
        int hy = top();
        int leftW = Math.min(300, cw / 2);
        Theme.card(g, cx, hy, leftW, 150);
        g.drawString(font, "CURRENT COMBO", cx + 14, hy + 10, Theme.MUTED);
        int cur = ComboTracker.current();
        big(g, "x" + cur, cx + 14, hy + 30, 5f, cur > 0 ? Theme.ACCENT2 : Theme.MUTED);
        g.fill(cx + 14, hy + 100, cx + leftW - 14, hy + 106, Theme.TRACK);
        Theme.hGradient(g, cx + 14, hy + 100, (int) ((leftW - 28) * ComboTracker.timeLeft()), 6, Theme.ACCENT, Theme.ACCENT2);
        g.drawString(font, String.format("%.1f hits/sec", ComboTracker.cps()), cx + 14, hy + 118, Theme.TEXT);
        g.drawString(font, "Resets after " + (Config.get().comboTimeoutMs / 1000.0) + "s with no hit, or when you take damage.", cx + 14, hy + 132, Theme.MUTED);

        int rx = cx + leftW + 8;
        int rw = cw - leftW - 8;
        int sw = (rw - 8) / 2;
        Theme.card(g, rx, hy, sw, 40);
        g.drawString(font, "Best combo", rx + 8, hy + 7, Theme.MUTED);
        g.drawString(font, "x" + ComboTracker.best(), rx + 8, hy + 22, Theme.ACCENT2);
        Theme.card(g, rx + sw + 8, hy, sw, 40);
        g.drawString(font, "Total hits", rx + sw + 16, hy + 7, Theme.MUTED);
        g.drawString(font, String.valueOf(ComboTracker.totalHits()), rx + sw + 16, hy + 22, Theme.TEXT);

        Theme.card(g, rx, hy + 48, rw, 102);
        g.drawString(font, "Recent combos", rx + 8, hy + 56, Theme.TEXT);
        List<Integer> rec = ComboTracker.recent();
        if (rec.isEmpty()) g.drawString(font, "Hit something to start one.", rx + 8, hy + 72, Theme.MUTED);
        int y = hy + 70;
        for (int i = 0; i < rec.size() && i < 7; i++) {
            g.drawString(font, "x" + rec.get(i), rx + 8, y, i == 0 ? Theme.TEXT : Theme.MUTED);
            y += 11;
        }
    }

    // ------------------------------------------------------------------ tab: team

    private int tgX, tgY, tgW, tgH, trX, trW;

    private void initTeam() {
        Config c = Config.get();
        int hy = top();
        addRenderableWidget(new FlatButton(cx + cw - 112, hy + 40, 100, 16, "Include me: " + (c.teamIncludeMe ? "ON" : "OFF"), b -> {
            c.teamIncludeMe = !c.teamIncludeMe;
            Config.save();
            rebuildWidgets();
        }, c.teamIncludeMe, false));

        tgX = cx;
        tgY = hy + 72;
        tgW = (int) (cw * 0.62);
        tgH = Math.max(100, cy + ch - tgY);
        trX = cx + tgW + 8;
        trW = cw - tgW - 8;
        rangeButtons(tgX + tgW - 8, tgY + 6, teamRange, i -> {
            teamRange = i;
            rebuildWidgets();
        });

        teamInput = edit(trX + 8, tgY + 8, trW - 62, "", 16, s -> {});
        teamInput.setHint(Component.literal("Teammate name"));
        addRenderableWidget(new FlatButton(trX + trW - 50, tgY + 8, 42, 16, "Add", b -> {
            TeamTracker.add(teamInput.getValue());
            rebuildWidgets();
        }, false, true));

        int y = tgY + 34 + (c.teamIncludeMe ? 30 : 0);
        for (String n : new ArrayList<>(c.teammates)) {
            if (y > tgY + tgH - 56) break;
            addRenderableWidget(new FlatButton(trX + trW - 22, y - 2, 14, 12, "x", b -> {
                TeamTracker.remove(n);
                rebuildWidgets();
            }));
            y += 30;
        }
        addRenderableWidget(new FlatButton(trX + 8, tgY + tgH - 24, trW - 16, 16, "Refresh now", b -> TeamTracker.refreshNow()));
    }

    private double teamAt(List<BalanceTracker.Point> me, long t) {
        Config c = Config.get();
        double sum = c.teamIncludeMe ? lerp(me, t) : 0;
        for (String n : c.teammates) sum += TeamTracker.lerp(n, t);
        return sum;
    }

    private void renderTeam(GuiGraphics g) {
        Config c = Config.get();
        int hy = top();
        long now = System.currentTimeMillis();
        int gx = tgX + 12, gy = tgY + 30, gw = tgW - 24, gh = tgH - 38;
        int key = teamRange * 100000 + gw + (c.teamIncludeMe ? 50000 : 0) + c.teammates.size() * 1000003;
        if (key != tmKey || now - tmAt > 1000) {
            tmKey = key;
            tmAt = now;
            List<BalanceTracker.Point> me = BalanceTracker.range(0);
            tmTotal = teamAt(me, now);
            tmDiff = tmTotal - teamAt(me, now - 86_400_000L);
            long first = c.teamIncludeMe && !me.isEmpty() ? me.get(0).t : Long.MAX_VALUE;
            for (String n : c.teammates) first = Math.min(first, TeamTracker.firstTime(n));
            tmVals = null;
            if (first != Long.MAX_VALUE && now - first >= 1000) {
                long span = RANGE_MS[teamRange];
                tmT0 = span == Long.MAX_VALUE ? first : now - span;
                tmT1 = now;
                tmVals = new double[Math.max(10, gw - 56)];
                for (int i = 0; i < tmVals.length; i++) tmVals[i] = teamAt(me, tmT0 + (now - tmT0) * i / Math.max(1, tmVals.length - 1));
                smooth(tmVals);
            }
        }
        shownTeam = ease(shownTeam, tmTotal);

        // header
        double total = tmTotal;
        double diff = tmDiff;
        Theme.card(g, cx, hy, cw, 64);
        g.drawString(font, "TEAM HOLDINGS", cx + 14, hy + 8, Theme.MUTED);
        String ts = BalanceTracker.money(shownTeam);
        big(g, ts, cx + 14, hy + 22, 2.6f, 0xFFFFFFFF);
        pillAt(g, BalanceTracker.signed(diff) + " 24h", cx + 14 + (int) (font.width(ts) * 2.6f) + 16, hy + 27, diff >= 0 ? Theme.GREEN : Theme.RED);
        String mem = (c.teammates.size() + (c.teamIncludeMe ? 1 : 0)) + " members";
        g.drawString(font, mem, cx + cw - 12 - font.width(mem), hy + 8, Theme.TEXT);
        String st = fit(TeamTracker.status, cw / 2);
        g.drawString(font, st, cx + cw - 12 - font.width(st), hy + 22, Theme.MUTED);
        Theme.hGradient(g, cx + 8, hy + 60, cw - 16, 1, Theme.ACCENT, Theme.a(Theme.ACCENT, 0));

        // chart
        Theme.card(g, tgX, tgY, tgW, tgH);
        g.drawString(font, "Team value", tgX + 12, tgY + 10, Theme.TEXT);
        if (tmVals == null) {
            String msg = c.teammates.isEmpty() ? "Add a teammate on the right to start" : "Waiting for balance replies...";
            g.drawString(font, msg, gx + (gw - font.width(msg)) / 2, gy + gh / 2, Theme.MUTED);
        } else {
            graph(g, gx, gy, gh, tmT0, tmT1, tmVals);
        }

        // members
        Theme.card(g, trX, tgY, trW, tgH);
        int y = tgY + 34;
        String myName = minecraft != null ? minecraft.getUser().getName() : "you";
        if (c.teamIncludeMe) y = memberRow(g, myName + " (you)", BalanceTracker.current(), BalanceTracker.hasData(), total, y, Theme.ACCENT);
        for (String n : c.teammates) {
            if (y > tgY + tgH - 56) break;
            y = memberRow(g, n, TeamTracker.current(n), TeamTracker.has(n), total, y, Theme.ACCENT2);
        }
    }

    private int memberRow(GuiGraphics g, String name, double v, boolean known, double total, int y, int color) {
        g.drawString(font, fit(name, trW - 90), trX + 8, y, Theme.TEXT);
        String vs = known ? BalanceTracker.compact(v) : "waiting...";
        g.drawString(font, vs, trX + trW - 28 - font.width(vs), y, known ? color : Theme.MUTED);
        double frac = known && total > 0 ? Math.max(0, Math.min(1, v / total)) : 0;
        int bw = trW - 16;
        g.fill(trX + 8, y + 11, trX + 8 + bw, y + 15, Theme.TRACK);
        Theme.hGradient(g, trX + 8, y + 11, (int) (bw * frac), 4, Theme.ACCENT, Theme.ACCENT2);
        String p = Math.round(frac * 100) + "%";
        g.drawString(font, p, trX + trW - 8 - font.width(p), y + 18, Theme.MUTED);
        return y + 30;
    }

    // ------------------------------------------------------------------ tab: auctions

    private int lx, ly, lw, lh;

    private void initAuctions() {
        int hy = top();
        lx = cx;
        lw = (int) (cw * 0.56);
        int bx = subTab(cx, hy, "Market", !watchOnly, () -> watchOnly = false);
        subTab(bx, hy, "Watchlist \u00b7 " + Config.get().watchlist.size(), watchOnly, () -> watchOnly = true);
        addRenderableWidget(new FlatButton(cx + cw - 56, hy, 56, 16, "Clear", b -> {
            AuctionTracker.clear();
            ahSelected = null;
            rebuildWidgets();
        }));

        EditBox search = edit(cx, hy + 22, lw, ahSearch, 40, s -> {
            ahSearch = s;
            ahScroll = 0;
        });
        search.setHint(Component.literal("Search items or sellers"));

        int sx = cx;
        for (int i = 0; i < SORTS.length; i++) {
            final int idx = i;
            int bw = font.width(SORTS[i]) + 12;
            addRenderableWidget(new FlatButton(sx, hy + 44, bw, 15, SORTS[i], b -> {
                sortIdx = idx;
                ahScroll = 0;
                rebuildWidgets();
            }, i == sortIdx, false));
            sx += bw + 3;
        }
        ly = hy + 64;
        lh = cy + ch - ly;

        if (ahSelected != null) {
            int rx = cx + lw + 8, rw = cw - lw - 8;
            boolean on = AuctionTracker.watching(ahSelected);
            addRenderableWidget(new FlatButton(rx + rw - 80, cy + ch - 24, 72, 16, on ? "Watching" : "Watch", b -> {
                AuctionTracker.toggleWatch(ahSelected);
                rebuildWidgets();
            }, false, on));
        }
    }

    private int subTab(int x, int y, String label, boolean sel, Runnable r) {
        int bw = font.width(label) + 14;
        addRenderableWidget(new FlatButton(x, y, bw, 16, label, b -> {
            r.run();
            ahScroll = 0;
            rebuildWidgets();
        }, sel, false));
        return x + bw + 4;
    }

    private void renderAuctions(GuiGraphics g) {
        int hy = top();
        String st = fit(AuctionTracker.status, cw - lw - 70);
        g.drawString(font, st, cx + cw - 64 - font.width(st), hy + 4, Theme.MUTED);

        List<AuctionTracker.Stats> rows = rows();
        Theme.card(g, lx, ly, lw, lh);
        if (rows.isEmpty()) {
            g.drawString(font, watchOnly ? "Nothing on your watchlist yet." : "No listings yet.", lx + 12, ly + 12, Theme.TEXT);
            g.drawString(font, "Run /ah and flip through the pages.", lx + 12, ly + 26, Theme.MUTED);
            g.drawString(font, "Every listing you can see gets recorded.", lx + 12, ly + 38, Theme.MUTED);
        } else {
            int vis = Math.max(1, (lh - 8) / ROW);
            ahScroll = Math.max(0, Math.min(ahScroll, rows.size() - vis));
            int y = ly + 4;
            for (int i = ahScroll; i < rows.size() && i < ahScroll + vis; i++) {
                AuctionTracker.Stats s = rows.get(i);
                boolean sel = s.name().equals(ahSelected);
                boolean hov = mouseX >= lx + 4 && mouseX < lx + lw - 8 && mouseY >= y && mouseY < y + ROW;
                if (sel) {
                    Theme.box(g, lx + 4, y, lw - 12, ROW - 1, Theme.mix(Theme.BG_TOP, Theme.ACCENT, 0.8), Theme.mix(Theme.BG_TOP, Theme.ACCENT, 0.35));
                    g.fill(lx + 5, y + 4, lx + 7, y + ROW - 5, Theme.ACCENT2);
                } else if (hov) {
                    g.fill(lx + 4, y, lx + lw - 8, y + ROW - 1, Theme.a(Theme.ACCENT, 0x1C));
                }
                ItemStack icon = AuctionTracker.icon(s.name());
                if (icon != null) g.renderItem(icon, lx + 10, y + 2);
                g.drawString(font, fit(s.name(), lw - 120), lx + 32, y + 2, Theme.TEXT);
                g.drawString(font, price(s.typical()) + " typical \u00b7 " + s.seen() + " seen", lx + 32, y + 12, Theme.MUTED);
                String cn = s.cheapestNow() > 0 ? price(s.cheapestNow()) : "\u2014";
                g.drawString(font, cn, lx + lw - 14 - font.width(cn), y + 2, s.cheapestNow() > 0 ? Theme.ACCENT2 : Theme.MUTED);
                if (!Double.isNaN(s.trendPct()) && Math.abs(s.trendPct()) >= 1) {
                    String tp = (s.trendPct() >= 0 ? "+" : "") + Math.round(s.trendPct()) + "%";
                    g.drawString(font, tp, lx + lw - 14 - font.width(tp), y + 12, s.trendPct() >= 0 ? Theme.GREEN : Theme.RED);
                }
                y += ROW;
            }
            if (rows.size() > vis) {
                int trackH = lh - 8;
                int thumbH = Math.max(12, trackH * vis / rows.size());
                int thumbY = ly + 4 + (trackH - thumbH) * ahScroll / Math.max(1, rows.size() - vis);
                g.fill(lx + lw - 6, ly + 4, lx + lw - 4, ly + 4 + trackH, Theme.TRACK);
                g.fill(lx + lw - 6, thumbY, lx + lw - 4, thumbY + thumbH, Theme.ACCENT);
            }
        }
        renderAuctionDetail(g, hy + 22);
    }

    private static List<AuctionTracker.Stats> rows() {
        String k = ahSearch + "|" + sortIdx + "|" + watchOnly;
        long now = System.currentTimeMillis();
        if (!k.equals(ahKey) || now - ahAt > 750) {
            ahKey = k;
            ahAt = now;
            ahRows = AuctionTracker.list(ahSearch, sortIdx, watchOnly);
        }
        return ahRows;
    }

    private void renderAuctionDetail(GuiGraphics g, int ry) {
        int rx = cx + lw + 8, rw = cw - lw - 8, rh = cy + ch - ry;
        Theme.card(g, rx, ry, rw, rh);
        long now0 = System.currentTimeMillis();
        if (now0 - dtAt > 750 || dtStats == null || !dtStats.name().equals(ahSelected)) {
            dtAt = now0;
            dtStats = ahSelected == null ? null : AuctionTracker.stats(ahSelected);
            dtSales = dtStats == null ? List.of() : AuctionTracker.sales(ahSelected);
            dtLive = dtStats == null ? List.of() : AuctionTracker.liveList(ahSelected);
        }
        AuctionTracker.Stats s = dtStats;
        if (s == null) {
            String m = "Pick an item on the left";
            g.drawString(font, m, rx + (rw - font.width(m)) / 2, ry + rh / 2, Theme.MUTED);
            return;
        }
        ItemStack icon = AuctionTracker.icon(s.name());
        if (icon != null) g.renderItem(icon, rx + 10, ry + 10);
        g.drawString(font, fit(s.name(), rw - 44), rx + 32, ry + 8, 0xFFFFFFFF);
        g.drawString(font, s.seen() + " seen \u00b7 " + s.upNow() + " up now \u00b7 " + ago(s.lastSeen()), rx + 32, ry + 19, Theme.MUTED);

        // stats grid
        int bx = rx + 8, by = ry + 34, bw = rw - 16;
        g.fill(bx, by, bx + bw, by + 52, Theme.a(0x000000, 0x40));
        double sellFast = s.cheapestNow() > 0 ? Math.min(s.typical(), s.cheapestNow() - 1) : s.typical();
        String trend = Double.isNaN(s.trendPct()) ? "\u2014" : (s.trendPct() >= 0 ? "+" : "") + Math.round(s.trendPct()) + "%";
        int col = bw / 3;
        statCell(g, bx + 6, by + 5, "TYPICAL", price(s.typical()), Theme.TEXT);
        statCell(g, bx + 6 + col, by + 5, "CHEAPEST NOW", s.cheapestNow() > 0 ? price(s.cheapestNow()) : "\u2014", Theme.ACCENT2);
        statCell(g, bx + 6 + col * 2, by + 5, "SELL FAST", price(Math.max(1, sellFast)), Theme.GREEN);
        statCell(g, bx + 6, by + 29, "LOWEST", price(s.low()), Theme.TEXT);
        statCell(g, bx + 6 + col, by + 29, "HIGHEST", price(s.high()), Theme.TEXT);
        statCell(g, bx + 6 + col * 2, by + 29, "TREND", trend, Double.isNaN(s.trendPct()) ? Theme.MUTED : s.trendPct() >= 0 ? Theme.GREEN : Theme.RED);

        // scatter of every price seen
        int sx = rx + 10, sy = by + 62, sw = rw - 70, sh = Math.max(30, ry + rh - 92 - sy);
        List<AuctionTracker.Sale> sales = AuctionTracker.sales(s.name());
        if (sales.size() > 120) sales = sales.subList(sales.size() - 120, sales.size());
        if (!sales.isEmpty() && sh > 30) {
            long t0 = sales.get(0).t, t1 = Math.max(t0 + 1, System.currentTimeMillis());
            double lo = s.low() * 0.9, hi = s.high() * 1.1;
            if (hi - lo < 1) hi = lo + 1;
            for (int i = 0; i < 4; i++) {
                int yy = sy + (sh - 1) * i / 3;
                g.fill(sx, yy, sx + sw, yy + 1, 0x18FFFFFF);
                g.drawString(font, price(hi - (hi - lo) * i / 3.0), sx + sw + 4, yy - 4, Theme.MUTED);
            }
            for (AuctionTracker.Sale sale : sales) {
                int px = sx + (int) ((sale.t - t0) * (sw - 3) / (t1 - t0));
                int py = sy + (int) ((hi - sale.price) / (hi - lo) * (sh - 3));
                g.fill(px, py, px + 3, py + 3, Theme.ACCENT2);
            }
            SimpleDateFormat fmt = new SimpleDateFormat("MMM dd HH:mm");
            String a = fmt.format(new Date(t0)), b = fmt.format(new Date(t1));
            g.drawString(font, a, sx, sy + sh + 3, Theme.MUTED);
            g.drawString(font, b, sx + sw - font.width(b), sy + sh + 3, Theme.MUTED);
        }

        // cheapest live listings
        int cy2 = ry + rh - 78;
        g.drawString(font, "CHEAPEST LISTINGS", rx + 10, cy2, Theme.MUTED);
        List<AuctionTracker.Sale> live = AuctionTracker.liveList(s.name());
        if (live.isEmpty()) g.drawString(font, "None seen in the last 10 minutes", rx + 10, cy2 + 12, Theme.a(Theme.MUTED, 0xAA));
        for (int i = 0; i < live.size() && i < 3; i++) {
            AuctionTracker.Sale l = live.get(i);
            int yy = cy2 + 12 + i * 11;
            g.fill(rx + 10, yy + 3, rx + 13, yy + 6, Theme.MUTED);
            g.drawString(font, fit(l.seller, rw / 2), rx + 18, yy, Theme.TEXT);
            g.drawString(font, fit(l.expires, 50), rx + rw / 2 + 20, yy, Theme.MUTED);
            String p = price(l.price);
            g.drawString(font, p, rx + rw - 10 - font.width(p), yy, Theme.TEXT);
        }
    }

    private void statCell(GuiGraphics g, int x, int y, String title, String value, int color) {
        g.drawString(font, title, x, y, Theme.a(Theme.MUTED, 0xBB));
        g.drawString(font, value, x, y + 10, color);
    }

    private static String price(double p) {
        return p == Math.floor(p) ? String.format("$%,d", (long) p) : String.format("$%,.2f", p);
    }

    private static String ago(long t) {
        long s = (System.currentTimeMillis() - t) / 1000;
        if (s < 60) return "just now";
        if (s < 3600) return s / 60 + "m ago";
        if (s < 86400) return s / 3600 + "h ago";
        return s / 86400 + "d ago";
    }

    // ------------------------------------------------------------------ tab: discord

    private void initDiscord() {
        Config c = Config.get();
        int hy = top();
        int fw = Math.min(320, cw - 20);

        labels.add(new Label("Bot token", cx, hy, Theme.MUTED));
        if (editingToken || c.botToken.isBlank()) {
            edit(cx, hy + 11, fw - 66, "", 200, v -> c.botToken = v.trim());
            addRenderableWidget(new FlatButton(cx + fw - 60, hy + 11, 60, 16, "Hide", b -> {
                editingToken = false;
                rebuildWidgets();
            }));
        } else {
            addRenderableWidget(new FlatButton(cx + fw - 60, hy + 11, 60, 16, "Change", b -> {
                editingToken = true;
                c.botToken = "";
                rebuildWidgets();
            }));
        }

        labeled("Your Discord ID", cx, hy + 36, fw, c.userId, 30, v -> c.userId = v.trim());
        labeled("Channel ID (codes are posted here)", cx, hy + 72, fw, c.channelId, 30, v -> c.channelId = v.trim());
        toggle(cx, hy + 110, fw, "Ping me on each working code", () -> c.pingUserOnPost, v -> c.pingUserOnPost = v);
        addRenderableWidget(new FlatButton(cx, hy + 134, fw / 2 - 3, 18, "Save", b -> Config.save(), false, true));
        addRenderableWidget(new FlatButton(cx + fw / 2 + 3, hy + 134, fw / 2 - 3, 18, "Send test message", b -> {
            Config.save();
            Discord.test();
        }));
    }

    private void renderDiscord(GuiGraphics g) {
        Config c = Config.get();
        int hy = top();
        int fw = Math.min(320, cw - 20);

        if (!(editingToken || c.botToken.isBlank())) {
            String t = c.botToken;
            String shown = "*".repeat(12) + (t.length() > 4 ? t.substring(t.length() - 4) : "");
            g.fill(cx, hy + 11, cx + fw - 66, hy + 27, Theme.CARD_BORDER);
            g.fill(cx + 1, hy + 12, cx + fw - 67, hy + 26, Theme.FIELD);
            g.drawString(font, shown, cx + 5, hy + 15, Theme.MUTED);
        }

        boolean ok = Discord.lastStatus.startsWith("OK");
        g.fill(cx, hy + 163, cx + 5, hy + 168, ok ? Theme.GREEN : Theme.MUTED);
        g.drawString(font, "Status: " + Discord.lastStatus, cx + 9, hy + 162, ok ? Theme.GREEN : Theme.MUTED);

        int hx = cx + fw + 20;
        if (cw - fw - 20 > 200) {
            Theme.card(g, hx, hy, cx + cw - hx, 164);
            int y = hy + 10;
            g.drawString(font, "How to set up", hx + 10, y, Theme.TEXT);
            String[] lines = {
                    "1. discord.com/developers > New Application > Bot",
                    "   > Reset Token, paste it here.",
                    "2. Invite the bot to your server with Send Messages",
                    "   and Embed Links.",
                    "3. Discord > Settings > Advanced > Developer Mode,",
                    "   then right-click your name / the channel > Copy ID.",
                    "",
                    "Working codes are posted to that channel so anyone",
                    "in the server can grab them."
            };
            y += 16;
            for (String l : lines) {
                g.drawString(font, l, hx + 10, y, Theme.MUTED);
                y += 11;
            }
        }
    }

    // ------------------------------------------------------------------ tab: settings

    private int themeY;

    private void initSettings() {
        int hy = top();
        int bx = cx;
        for (int i = 0; i < PAGES.length; i++) {
            final int idx = i;
            int bw = font.width(PAGES[i]) + 14;
            addRenderableWidget(new FlatButton(bx, hy, bw, 16, PAGES[i], b -> {
                page = idx;
                rebuildWidgets();
            }, i == page, false));
            bx += bw + 4;
        }
        int y = hy + 26;
        switch (page) {
            case 1 -> settingsThemes(y);
            case 2 -> settingsAuctionBank(y);
            case 3 -> settingsTeam(y);
            default -> settingsGeneral(y);
        }
    }

    private void settingsGeneral(int hy) {
        Config c = Config.get();
        int colW = (cw - 12) / 2;
        int lx2 = cx, rx = cx + colW + 12;
        int s = 30;

        labels.add(new Label("BALANCE", lx2, hy, Theme.ACCENT2));
        labeled("Balance command", lx2, hy + 12, colW, c.balCommand, 60, v -> c.balCommand = v);
        labeled("Balance regex (group 1 = number)", lx2, hy + 12 + s, colW, c.balRegex, 120, v -> c.balRegex = v);
        labeled("Balance goal ($)", rx, hy + 12, colW / 2 - 4, String.valueOf((long) c.goal), 15, v -> {
            try {
                c.goal = Double.parseDouble(v.trim());
            } catch (Exception ignored) {
            }
        });
        numField("/bal every (sec)", rx + colW / 2 + 4, hy + 12, colW / 2 - 4, c.balIntervalSeconds, 5, v -> c.balIntervalSeconds = v);

        int ty = hy + 12 + s * 2 + 6;
        int tw = (cw - 8) / 2;
        toggle(cx, ty, tw, "Track balance", () -> c.balEnabled, v -> c.balEnabled = v);
        toggle(cx + tw + 8, ty, tw, "Hide /bal reply", () -> c.hideBalReply, v -> c.hideBalReply = v);
    }

    private static int themeScroll;
    private static final int T_COLS = 4, T_GAP = 6, T_H = 38;

    private void settingsThemes(int y) {
        themeY = y + 14;
    }

    private int themeW() {
        return (cw - 10 - T_GAP * (T_COLS - 1)) / T_COLS;
    }

    private int themeMaxScroll() {
        int rows = (Theme.count() + T_COLS - 1) / T_COLS;
        return Math.max(0, rows * (T_H + T_GAP) - T_GAP - (cy + ch - themeY));
    }

    private void renderThemes(GuiGraphics g) {
        g.drawString(font, "Theme", cx, themeY - 12, Theme.TEXT);
        g.drawString(font, Theme.count() + " themes. Scroll to see them all.", cx + 40, themeY - 12, Theme.MUTED);
        int tw = themeW();
        int top = themeY, bot = cy + ch;
        themeScroll = Math.max(0, Math.min(themeScroll, themeMaxScroll()));
        g.enableScissor(cx, top, cx + cw, bot);
        for (int i = 0; i < Theme.count(); i++) {
            int tx = cx + (i % T_COLS) * (tw + T_GAP), ty = themeY + (i / T_COLS) * (T_H + T_GAP) - themeScroll;
            if (ty + T_H < top || ty > bot) continue;
            Theme.Def d = Theme.THEMES[i];
            boolean sel = i == Config.get().theme;
            boolean hov = mouseX >= tx && mouseX < tx + tw && mouseY >= Math.max(ty, top) && mouseY < Math.min(ty + T_H, bot);
            Theme.box(g, tx, ty, tw, T_H, sel || hov ? d.accent2() : Theme.mix(d.bgTop(), d.accent(), 0.35), d.bgBot());
            g.fillGradient(tx + 2, ty + 2, tx + tw - 2, ty + T_H - 2, Theme.mix(d.bgTop(), d.accent(), 0.12), d.bgBot());
            g.drawString(font, fit(d.name(), tw - 40), tx + 8, ty + 6, 0xFFFFFFFF);
            g.drawString(font, fit(d.blurb(), tw - 16), tx + 8, ty + 17, Theme.mix(0xFFFFFFFF, d.bgTop(), 0.45));
            Theme.hGradient(g, tx + 8, ty + T_H - 7, tw - 16, 2, d.accent(), d.accent2());
            int dx = tx + tw - 26;
            g.fill(dx, ty + 7, dx + 4, ty + 11, d.accent());
            g.fill(dx + 7, ty + 7, dx + 11, ty + 11, 0xFFFFFFFF);
            g.fill(dx + 14, ty + 7, dx + 18, ty + 11, d.accent2());
            if (sel) g.fill(tx + tw - 10, ty + T_H - 12, tx + tw - 6, ty + T_H - 8, d.accent2());
        }
        g.disableScissor();

        int max = themeMaxScroll();
        if (max > 0) {
            int trackH = bot - top;
            int thumbH = Math.max(14, trackH * trackH / (trackH + max));
            int thumbY = top + (trackH - thumbH) * themeScroll / max;
            g.fill(cx + cw - 4, top, cx + cw - 2, bot, Theme.TRACK);
            g.fill(cx + cw - 4, thumbY, cx + cw - 2, thumbY + thumbH, Theme.ACCENT);
        }
    }

    private void settingsAuctionBank(int hy) {
        Config c = Config.get();
        int colW = (cw - 12) / 2;
        int rx = cx + colW + 12;
        int s = 30;
        labels.add(new Label("AUCTION HOUSE", cx, hy, Theme.ACCENT2));
        labeled("/ah menu title contains", cx, hy + 12, colW, c.ahTitle, 40, v -> c.ahTitle = v);
        labeled("Price regex (group 1 = price)", cx, hy + 12 + s, colW, c.ahPriceRegex, 200, v -> c.ahPriceRegex = v);
        labeled("Seller regex (group 1 = name)", cx, hy + 12 + s * 2, colW, c.ahSellerRegex, 200, v -> c.ahSellerRegex = v);
        labeled("Time left regex (group 1)", cx, hy + 12 + s * 3, colW, c.ahTimeRegex, 200, v -> c.ahTimeRegex = v);
        toggle(cx, hy + 12 + s * 4 + 4, colW, "Deal overlay in /ah", () -> c.ahOverlay, v -> c.ahOverlay = v);
        toggle(cx, hy + 12 + s * 4 + 26, colW, "Show item worth in tooltips", () -> c.showWorth, v -> c.showWorth = v);
        numField("Overlay: ignore within (%)", cx, hy + 12 + s * 5 + 22, colW, c.ahOverlayMinPct, 0, v -> c.ahOverlayMinPct = v);

        labels.add(new Label("BANK HELPER", rx, hy, Theme.ACCENT2));
        labeled("Bank menu title contains", rx, hy + 12, colW / 2 - 4, c.bankTitle, 40, v -> c.bankTitle = v);
        numField("Coins per bag", rx + colW / 2 + 4, hy + 12, colW / 2 - 4, c.coinsPerBag, 1, v -> c.coinsPerBag = v);
        labeled("Bag item name contains", rx, hy + 12 + s, colW / 2 - 4, c.bagName, 40, v -> c.bagName = v);
        labeled("Bank coins regex (group 1)", rx + colW / 2 + 4, hy + 12 + s, colW / 2 - 4, c.bankCoinsRegex, 120, v -> c.bankCoinsRegex = v);
        numField("Deconvert slot # (-1 auto)", rx, hy + 12 + s * 2, colW / 2 - 4, c.bankDeconvertSlot, -1, v -> c.bankDeconvertSlot = v);
        toggle(rx + colW / 2 + 4, hy + 12 + s * 2 + 10, colW / 2 - 4, "Reopen /bank if it closes", () -> c.bankAutoReopen, v -> c.bankAutoReopen = v);
        labeled("Make command (blank = click the buttons) {bags} {coins}", rx, hy + 12 + s * 3, colW, c.bankMakeCommand, 100, v -> c.bankMakeCommand = v);
        labeled("Deconvert command (blank = click the buttons)", rx, hy + 12 + s * 4, colW, c.bankDeconvertCommand, 100, v -> c.bankDeconvertCommand = v);
        labels.add(new Label("Make: left click the red wool, right click the anvil. Deconvert:", rx, hy + 12 + s * 5 + 4, Theme.MUTED));
        labels.add(new Label("left click the anvil, then the green wool. All found automatically.", rx, hy + 12 + s * 5 + 15, Theme.MUTED));
        labels.add(new Label("Wrong slot? Use the Set slot buttons in the bank panel.", rx, hy + 12 + s * 5 + 26, Theme.MUTED));
    }

    private void settingsTeam(int hy) {
        Config c = Config.get();
        int colW = (cw - 12) / 2;
        labeled("Teammate balance command ({name} = their name)", cx, hy, colW, c.teamBalCommand, 80, v -> c.teamBalCommand = v);
        numField("Check each teammate every (sec)", cx, hy + 30, colW, c.teamIntervalSeconds, 5, v -> c.teamIntervalSeconds = v);
        toggle(cx, hy + 64, colW, "Reply must contain their name", () -> c.teamRequireName, v -> c.teamRequireName = v);
        labels.add(new Label("The reply is read with your Balance regex (General page).", cx, hy + 90, Theme.MUTED));
        labels.add(new Label("Turn the name check off if your server's reply doesn't say who it's for.", cx, hy + 102, Theme.MUTED));
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        if (super.mouseClicked(e, doubleClick)) return true;
        if (tab == Tab.SETTINGS && page == 1 && e.button() == 0) {
            double mx = e.x(), my = e.y();
            int tw = themeW();
            if (mx >= cx && mx < cx + cw - 6 && my >= themeY && my < cy + ch) {
                int col = (int) ((mx - cx) / (tw + T_GAP));
                int row = (int) ((my - themeY + themeScroll) / (T_H + T_GAP));
                int i = row * T_COLS + col;
                boolean insideTile = (mx - cx) - col * (tw + T_GAP) < tw && (my - themeY + themeScroll) - row * (T_H + T_GAP) < T_H;
                if (col < T_COLS && i >= 0 && i < Theme.count() && insideTile) {
                    Theme.apply(i);
                    Config.get().theme = i;
                    Config.save();
                    return true;
                }
            }
        }
        if (tab == Tab.AUCTIONS && e.button() == 0) {
            double mx = e.x(), my = e.y();
            if (mx >= lx && mx < lx + lw - 8 && my >= ly + 4 && my < ly + lh - 4) {
                int i = ahScroll + (int) ((my - ly - 4) / ROW);
                List<AuctionTracker.Stats> rows = rows();
                if (i >= 0 && i < rows.size()) {
                    ahSelected = rows.get(i).name();
                    rebuildWidgets();
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (tab == Tab.SETTINGS && page == 1) {
            themeScroll = Math.max(0, Math.min(themeMaxScroll(), themeScroll - (int) Math.signum(sy) * 22));
            return true;
        }
        if (tab == Tab.AUCTIONS && mx >= lx && mx < lx + lw && my >= ly && my < ly + lh) {
            ahScroll = Math.max(0, ahScroll - (int) Math.signum(sy) * 2);
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        // intentionally empty: render() draws our own background
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        mouseX = mx;
        mouseY = my;
        g.fill(0, 0, width, height, 0x99000000);

        Theme.box(g, x0, y0, w, h, Theme.PANEL_BORDER, Theme.BG_BOT);
        g.fillGradient(x0 + 2, y0 + 2, x0 + w - 2, y0 + h - 2, Theme.BG_TOP, Theme.BG_BOT);
        Theme.scene(g, x0 + 2, y0 + 2, w - 4, h - 4);
        g.fillGradient(x0 + 2, y0 + h - 8, x0 + w - 2, y0 + h - 2, Theme.a(Theme.ACCENT, 0), Theme.a(Theme.ACCENT, 0x88));

        renderSidebar(g);
        big(g, tab.title, cx, cy + 5, 1.5f, 0xFFFFFFFF);
        renderHeader(g);

        switch (tab) {
            case OVERVIEW -> renderOverview(g);
            case COMBO -> renderCombo(g);
            case TEAM -> renderTeam(g);
            case AUCTIONS -> renderAuctions(g);
            case DISCORD -> renderDiscord(g);
            case SETTINGS -> {
                if (page == 1) renderThemes(g);
            }
        }
        for (Label l : labels) g.drawString(font, l.text(), l.x(), l.y(), l.color());

        super.render(g, mx, my, delta);
        renderTabLabels(g);
    }

    private void renderSidebar(GuiGraphics g) {
        int sx = x0 + 6, sw = SB + 8;
        Theme.box(g, sx, y0 + 6, sw, h - 12, Theme.SIDEBAR_BORDER, Theme.SIDEBAR);

        // logo
        int lx0 = sx + 8, ly0 = y0 + 14;
        Theme.box(g, lx0, ly0, 16, 16, Theme.ACCENT, Theme.mix(Theme.ACCENT, Theme.ACCENT2, 0.5));
        g.fill(lx0 + 5, ly0 + 5, lx0 + 11, ly0 + 11, 0xFFFFFFFF);
        g.drawString(font, "Ess Codes", lx0 + 22, ly0, Theme.ACCENT2);
        g.drawString(font, "INSIGHTS", lx0 + 22, ly0 + 10, Theme.MUTED);

        // wallet
        int wy = y0 + h - 56, wx = sx + 4, ww = sw - 8;
        if (wy > tabY(Tab.values().length) + 4) {
            Theme.card(g, wx, wy, ww, 44);
            g.drawString(font, "Wallet", wx + 6, wy + 6, Theme.MUTED);
            g.fill(wx + ww - 10, wy + 7, wx + ww - 5, wy + 12, BalanceTracker.hasData() ? Theme.GREEN : Theme.MUTED);
            g.drawString(font, BalanceTracker.hasData() ? BalanceTracker.compact(BalanceTracker.current()) : "--", wx + 6, wy + 26, Theme.TEXT);
            spark(g, wx + ww - 46, wy + 22, 40, 14);
        }
    }

    /** Drawn after the widgets: the selected tab's button paints a solid box, which used to hide its own text. */
    private void renderTabLabels(GuiGraphics g) {
        Tab[] tabs = Tab.values();
        for (int i = 0; i < tabs.length; i++) {
            boolean sel = tabs[i] == tab;
            int ty = tabY(i);
            g.fill(x0 + 18, ty + 7, x0 + 22, ty + 11, sel ? Theme.ACCENT2 : Theme.a(Theme.MUTED, 0x99));
            g.drawString(font, tabs[i].label, x0 + 28, ty + 6, sel ? 0xFFFFFFFF : Theme.TEXT);
            String n = String.valueOf(i + 1);
            g.drawString(font, n, x0 + 10 + SB - 8 - font.width(n), ty + 6, sel ? Theme.ACCENT2 : Theme.a(Theme.MUTED, 0xB0));
        }
    }

    private void spark(GuiGraphics g, int x, int y, int sw, int sh) {
        long now = System.currentTimeMillis();
        if (spVals == null || spVals.length != sw || now - spAt > 1000) {
            spAt = now;
            spVals = null;
            List<BalanceTracker.Point> pts = BalanceTracker.range(now - 86_400_000L);
            if (pts.size() >= 2) {
                long t0 = pts.get(0).t;
                spVals = new double[sw];
                for (int i = 0; i < sw; i++) spVals[i] = lerp(pts, t0 + (now - t0) * i / Math.max(1, sw - 1));
            }
        }
        if (spVals == null) return;
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        for (double v : spVals) {
            min = Math.min(min, v);
            max = Math.max(max, v);
        }
        if (max - min < 1) max = min + 1;
        int prev = -1;
        for (int i = 0; i < sw; i += 2) {
            int yy = y + (int) ((max - spVals[i]) / (max - min) * (sh - 1));
            int a = prev < 0 ? yy : Math.min(yy, prev), b = prev < 0 ? yy : Math.max(yy, prev);
            g.fill(x + i, a, x + i + 2, b + 1, Theme.GREEN);
            prev = yy;
        }
    }

    private void renderHeader(GuiGraphics g) {
        String name = minecraft != null ? minecraft.getUser().getName() : "";
        boolean live = Config.get().balEnabled && minecraft != null && minecraft.player != null;
        String lt = live ? "Live \u00b7 next /bal " + BalanceTracker.secondsUntilNext() + "s" : "Paused (not in a world)";
        int color = live ? Theme.GREEN : Theme.MUTED;
        int pw = font.width(lt) + 22;
        int px = x0 + w - 36 - pw;
        pillAt(g, lt, px, cy + 3, color);
        g.drawString(font, name, px - 8 - font.width(name), cy + 7, Theme.TEXT);
    }

    /** Draws a rounded status pill with a dot. Returns its right edge. */
    private int pillAt(GuiGraphics g, String text, int x, int y, int color) {
        int pw = font.width(text) + 22;
        Theme.box(g, x, y, pw, 16, Theme.mix(Theme.BG_TOP, color, 0.6), Theme.mix(Theme.BG_BOT, color, 0.14));
        g.fill(x + 7, y + 6, x + 11, y + 10, color);
        g.drawString(font, text, x + 15, y + 4, color);
        return x + pw;
    }

    // ------------------------------------------------------------------ drawing helpers

    private void big(GuiGraphics g, String s, int x, int y, float scale, int color) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.drawString(font, s, 0, 0, color);
        g.pose().popMatrix();
    }

    private void ring(GuiGraphics g, int cxr, int cyr, int r, double frac) {
        for (int d = 0; d < 360; d += 6) {
            double a = Math.toRadians(d - 90);
            int px = cxr + (int) Math.round(Math.cos(a) * r);
            int py = cyr + (int) Math.round(Math.sin(a) * r);
            g.fill(px - 1, py - 1, px + 2, py + 2, d <= frac * 360 ? Theme.mix(Theme.ACCENT, Theme.ACCENT2, d / 360.0) : Theme.TRACK);
        }
    }

    private String fit(String s, int maxW) {
        if (s == null || maxW <= 0) return "";
        if (font.width(s) <= maxW) return s;
        while (s.length() > 1 && font.width(s + "...") > maxW) s = s.substring(0, s.length() - 1);
        return s + "...";
    }
}
