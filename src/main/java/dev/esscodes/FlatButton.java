package dev.esscodes;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Flat button whose colours follow the current Theme. */
public class FlatButton extends Button {
    private boolean selected;
    private final boolean accent;
    private boolean ghost;

    public FlatButton(int x, int y, int w, int h, String label, OnPress press, boolean selected, boolean accent) {
        super(x, y, w, h, Component.literal(label), press, DEFAULT_NARRATION);
        this.selected = selected;
        this.accent = accent;
    }

    public FlatButton(int x, int y, int w, int h, String label, OnPress press) {
        this(x, y, w, h, label, press, false, false);
    }

    /** A transparent clickable area: draws only a tint on hover / selection. Text is drawn by the screen. */
    public static FlatButton ghost(int x, int y, int w, int h, OnPress press, boolean selected) {
        FlatButton b = new FlatButton(x, y, w, h, "", press, selected, false);
        b.ghost = true;
        return b;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    @Override
    public void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        int x = getX(), y = getY(), w = getWidth(), h = getHeight();
        boolean hover = isHoveredOrFocused();
        if (ghost) {
            if (selected) {
                Theme.box(g, x, y, w, h, Theme.mix(Theme.BG_TOP, Theme.ACCENT, 0.75), Theme.mix(Theme.BG_TOP, Theme.ACCENT, 0.3));
                g.fill(x + 1, y + 3, x + 3, y + h - 3, Theme.ACCENT2);
            } else if (hover) {
                g.fill(x + 1, y + 1, x + w - 1, y + h - 1, Theme.a(Theme.ACCENT, 0x22));
            }
            return;
        }
        int border;
        int fill;
        int text;
        if (accent) {
            border = Theme.mix(Theme.ACCENT, 0xFFFFFFFF, hover ? 0.25 : 0.0);
            fill = Theme.mix(Theme.BG_TOP, Theme.ACCENT, hover ? 0.75 : 0.6);
            text = 0xFFFFFFFF;
        } else if (selected) {
            border = Theme.ACCENT;
            fill = Theme.mix(Theme.BG_TOP, Theme.ACCENT, 0.45);
            text = 0xFFFFFFFF;
        } else {
            border = hover ? Theme.mix(Theme.CARD_BORDER, Theme.ACCENT, 0.7) : Theme.CARD_BORDER;
            fill = hover ? Theme.mix(Theme.BG_TOP, Theme.ACCENT, 0.16) : Theme.mix(Theme.BG_TOP, Theme.BG_BOT, 0.5);
            text = Theme.TEXT;
        }
        Theme.box(g, x, y, w, h, border, fill);
        String s = getMessage().getString();
        int tw = uiFont().width(s);
        g.drawString(uiFont(), s, x + (w - tw) / 2, y + (h - 8) / 2, text);
    }

    private static net.minecraft.client.gui.Font uiFont() {
        return net.minecraft.client.Minecraft.getInstance().font;
    }
}
