package dev.esscodes;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Built from the prices AuctionTracker has recorded.
 * 1) /ah menu: a listing cheaper than the item's usual price gets a green box and the % under; one priced above it gets a red
 *    box and the % over. Drawn from ContainerScreenMixin, before the tooltip.
 * 2) Tooltips: any item you hover shows "Worth: $x"; cheap /ah listings also show how far under usual they are.
 */
public final class AhOverlay {
    private static final Map<Integer, Double> deals = new HashMap<>();
    private static int cachedFor = -1;
    private static long cachedAt;

    private AhOverlay() {}

    public static void register() {
        ItemTooltipCallback.EVENT.register((stack, ctx, type, lines) -> {
            Config c = Config.get();
            if (c.ahOverlay) {
                double pct = AuctionTracker.dealPct(stack);
                if (!Double.isNaN(pct) && pct <= -Math.max(1, c.ahOverlayMinPct)) {
                    lines.add(Component.literal("Good buy: " + Math.round(-pct) + "% under usual price").withStyle(ChatFormatting.GREEN));
                } else if (!Double.isNaN(pct) && pct >= Math.max(1, c.ahOverlayMinPct)) {
                    lines.add(Component.literal("Overpriced: " + Math.round(pct) + "% over usual price").withStyle(ChatFormatting.RED));
                }
            }
            if (c.showWorth) {
                double w = AuctionTracker.worth(stack);
                if (!Double.isNaN(w) && w > 0) {
                    int n = Math.max(1, stack.getCount());
                    String txt = "Worth: " + money(w) + (n > 1 ? "  (x" + n + " = " + money(w * n) + ")" : "");
                    lines.add(Component.literal(txt).withStyle(ChatFormatting.GOLD));
                }
            }
        });
    }

    private static String money(double v) {
        return v == Math.floor(v) ? String.format("$%,d", (long) v) : String.format("$%,.2f", v);
    }

    private static void refresh(AbstractContainerScreen<?> cs, long now) {
        int min = Math.max(1, Config.get().ahOverlayMinPct);
        deals.clear();
        List<Slot> slots = cs.getMenu().slots;
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            if (slot.container instanceof Inventory) continue; // only the listings, not your own items
            ItemStack st = slot.getItem();
            if (st.isEmpty()) continue;
            double pct = AuctionTracker.dealPct(st);
            if (Double.isNaN(pct) || Math.abs(pct) < min) continue; // only listings clearly under (green) or over (red) the usual price
            deals.put(i, pct);
        }
        cachedFor = cs.getMenu().containerId;
        cachedAt = now;
    }

    /** Called from ContainerScreenMixin at the end of the screen's render (leftPos/topPos are the real menu position). */
    public static void render(AbstractContainerScreen<?> cs, GuiGraphics g, int left, int top, int width) {
        if (!Config.get().ahOverlay || !AuctionTracker.isAuction(cs)) return;
        long now = System.currentTimeMillis();
        // work out the deals a few times a second instead of every frame
        if (cachedFor != cs.getMenu().containerId || now - cachedAt > 400) refresh(cs, now);
        if (deals.isEmpty()) return;

        Font font = Minecraft.getInstance().font;
        List<Slot> slots = cs.getMenu().slots;
        for (Map.Entry<Integer, Double> e : deals.entrySet()) {
            if (e.getKey() >= slots.size()) continue;
            Slot slot = slots.get(e.getKey());
            double pct = e.getValue();
            boolean cheap = pct < 0;
            int base = cheap ? Theme.GREEN : Theme.RED;
            int x = left + slot.x, y = top + slot.y;
            int alpha = 0x28 + (int) Math.min(0x48, Math.abs(pct) * 1.2);
            g.fill(x, y, x + 16, y + 16, Theme.a(base & 0xFFFFFF, alpha));
            int edge = Theme.a(base, 0xCC);
            g.fill(x - 1, y - 1, x + 17, y, edge);
            g.fill(x - 1, y + 16, x + 17, y + 17, edge);
            g.fill(x - 1, y, x, y + 16, edge);
            g.fill(x + 16, y, x + 17, y + 16, edge);

            String t = (cheap ? "-" : "+") + Math.round(Math.abs(pct)) + "%";
            g.pose().pushMatrix();
            g.pose().translate(x + 17, y + 9);
            g.pose().scale(0.7f, 0.7f);
            g.drawString(font, t, -font.width(t), 0, base);
            g.pose().popMatrix();
        }

        int good = 0, over = 0;
        for (double v : deals.values()) if (v < 0) good++; else over++;
        String n = good + (good == 1 ? " good buy" : " good buys") + " \u00b7 " + over + " overpriced";
        g.drawString(font, n, left + width - 8 - font.width(n), top + 6, over > good ? Theme.RED : Theme.GREEN);
    }
}
