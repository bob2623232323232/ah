package dev.esscodes;

import net.minecraft.client.gui.GuiGraphics;

/** Colours, themes and small drawing helpers shared by the panel, buttons and the bank overlay. */
public final class Theme {
    public static final int NONE = 0, EMBERS = 1, STARS = 2, SNOW = 3, RAIN = 4, FIREFLY = 5, BUBBLES = 6, DRIFT = 7;

    public record Def(String name, String blurb, int accent, int accent2, int bgTop, int bgBot, int scene) {}

    public static final Def[] THEMES = {
            new Def("Inferno", "Flames and embers", 0xFFFF7A1A, 0xFFFFC53D, 0xFF2A140A, 0xFF120905, EMBERS),
            new Def("Midnight", "Aurora and shooting stars", 0xFF8B5CF6, 0xFF22D3EE, 0xFF141733, 0xFF090B1A, STARS),
            new Def("Emerald", "Digital rain", 0xFF34D399, 0xFFA3E635, 0xFF0C2018, 0xFF06110C, RAIN),
            new Def("Frost", "Ice crystals and snow", 0xFF38BDF8, 0xFFE0F2FE, 0xFF0F2233, 0xFF08121C, SNOW),
            new Def("Sakura", "Blossoms and petals", 0xFFF472B6, 0xFFFBCFE8, 0xFF2A1220, 0xFF150A10, SNOW),
            new Def("Luxe Gold", "Art deco gold shimmer", 0xFFFBBF24, 0xFFFDE68A, 0xFF241C0A, 0xFF110D04, STARS),
            new Def("Abyss", "Light rays and bubbles", 0xFF06B6D4, 0xFF3B82F6, 0xFF0A1E2A, 0xFF050E15, EMBERS),
            new Def("Synthwave", "Neon grid and CRT", 0xFFEC4899, 0xFF22D3EE, 0xFF241038, 0xFF0F0618, STARS),
            new Def("Nebula", "Spiral galaxy and stardust", 0xFFC084FC, 0xFFF0ABFC, 0xFF1C1030, 0xFF0B0616, STARS),
            new Def("Thunder", "Rain and lightning", 0xFF93C5FD, 0xFFFDE047, 0xFF141C2A, 0xFF080C14, RAIN),
            new Def("Cyberpunk", "Circuit traces and data", 0xFF22D3EE, 0xFFFDE047, 0xFF101A24, 0xFF060A10, RAIN),
            new Def("Blood Moon", "A red moon and drifting fog", 0xFFEF4444, 0xFFFB923C, 0xFF2A0C0C, 0xFF120505, EMBERS),
            new Def("Solar Flare", "A burning sun and corona", 0xFFF97316, 0xFFFACC15, 0xFF2A1406, 0xFF140803, EMBERS),
            new Def("Toxic", "Bubbling radioactive goo", 0xFFA3E635, 0xFF84CC16, 0xFF152008, 0xFF0A1004, EMBERS),
            new Def("Cotton Candy", "Soft pastel lava lamp", 0xFFF9A8D4, 0xFF93C5FD, 0xFF2A1A2E, 0xFF140C18, SNOW),
            new Def("Sunset Drive", "Outrun sun over a neon road", 0xFFFB7185, 0xFFFB923C, 0xFF2A1024, 0xFF120610, STARS),
            new Def("Amethyst", "Crystal geode and glints", 0xFFA855F7, 0xFFD8B4FE, 0xFF1E1233, 0xFF0D0818, STARS),
            new Def("Firefly Forest", "Fireflies in the moonlight", 0xFFBEF264, 0xFFFDE68A, 0xFF0F1E12, 0xFF060E08, FIREFLY),
            new Def("Noir", "Clean monochrome, no noise", 0xFFE5E7EB, 0xFF9CA3AF, 0xFF1A1A1A, 0xFF0A0A0A, NONE),
            new Def("The End", "Void stars and an end crystal", 0xFFA78BFA, 0xFF5EEAD4, 0xFF120F22, 0xFF07060F, STARS),
            new Def("Prism", "Holographic rainbow light", 0xFFF472B6, 0xFF67E8F9, 0xFF1A1428, 0xFF0A0814, STARS),
            new Def("Deep Dark", "Sculk veins and sonic pulses", 0xFF2DD4BF, 0xFF0EA5E9, 0xFF0A1A1C, 0xFF040B0C, FIREFLY),
            new Def("Glitch", "Corrupted signal, RGB tears", 0xFFF43F5E, 0xFF22D3EE, 0xFF1A0E14, 0xFF0A060A, RAIN),
            new Def("Aurora", "Green and blue night lights", 0xFF4ADE80, 0xFF60A5FA, 0xFF0B1F24, 0xFF050F12, STARS),
            new Def("Ocean Breeze", "Rising sea bubbles", 0xFF2DD4BF, 0xFF7DD3FC, 0xFF0B2230, 0xFF050F17, BUBBLES),
            new Def("Lava Lamp", "Slow glowing blobs", 0xFFFB7185, 0xFFFBBF24, 0xFF2B1018, 0xFF14070B, BUBBLES),
            new Def("Matcha", "Soft green fireflies", 0xFF86EFAC, 0xFFD9F99D, 0xFF14201A, 0xFF09110D, FIREFLY),
            new Def("Rose Gold", "Warm pink shimmer", 0xFFFDA4AF, 0xFFFCD9B6, 0xFF2A1A1E, 0xFF140C0F, STARS),
            new Def("Copper", "Hot metal sparks", 0xFFFB923C, 0xFF5EEAD4, 0xFF24160E, 0xFF110A06, EMBERS),
            new Def("Ice Cave", "Cold glints and falling frost", 0xFF67E8F9, 0xFFBAE6FD, 0xFF0C1E2B, 0xFF050E16, SNOW),
            new Def("Desert Dune", "Wind-blown sand", 0xFFFBBF24, 0xFFFB923C, 0xFF2A2010, 0xFF140F07, DRIFT),
            new Def("Neon Tokyo", "Rainy neon streets", 0xFFF0ABFC, 0xFF22D3EE, 0xFF1B0F2E, 0xFF09051A, RAIN),
            new Def("Vaporwave", "Pastel drifting haze", 0xFFC084FC, 0xFF5EEAD4, 0xFF221336, 0xFF0E0719, DRIFT),
            new Def("Mint Chip", "Cool mint and cream", 0xFF6EE7B7, 0xFF93C5FD, 0xFF10221E, 0xFF08110F, SNOW),
            new Def("Sunrise", "Golden morning dust", 0xFFFDBA74, 0xFFFDE68A, 0xFF2B1A12, 0xFF150C08, DRIFT),
            new Def("Twilight", "Indigo dusk and early stars", 0xFF818CF8, 0xFFF9A8D4, 0xFF181630, 0xFF0A0916, STARS),
            new Def("Jungle", "Humid night and glowing bugs", 0xFF4ADE80, 0xFFFACC15, 0xFF0F2010, 0xFF06100A, FIREFLY),
            new Def("Coral Reef", "Warm coral over teal water", 0xFFFB7185, 0xFF2DD4BF, 0xFF0F2429, 0xFF061215, BUBBLES),
            new Def("Crimson", "Deep red embers", 0xFFDC2626, 0xFFFCA5A5, 0xFF230A0C, 0xFF0F0405, EMBERS),
            new Def("Obsidian", "Polished black, no noise", 0xFFA1A1AA, 0xFFE4E4E7, 0xFF16161A, 0xFF08080A, NONE),
            new Def("Lavender Fields", "Purple haze and mint", 0xFFC4B5FD, 0xFFA7F3D0, 0xFF1D1830, 0xFF0C0916, DRIFT),
            new Def("Arctic Night", "Polar sky and green glow", 0xFF93C5FD, 0xFF4ADE80, 0xFF0B1426, 0xFF050A14, STARS),
            new Def("Candy Apple", "Sweet red snowfall", 0xFFF43F5E, 0xFFFDA4AF, 0xFF2A0F18, 0xFF14070C, SNOW),
            new Def("Steel", "Brushed metal, no noise", 0xFF94A3B8, 0xFF38BDF8, 0xFF161B24, 0xFF0A0D12, NONE),
            new Def("Honey", "Amber glow and drifting lights", 0xFFFACC15, 0xFFFB923C, 0xFF2A2108, 0xFF140F04, FIREFLY),
            new Def("Void", "Violet deep space", 0xFF7C3AED, 0xFFE879F9, 0xFF0F0A1E, 0xFF05030C, STARS),
            new Def("Storm", "Heavy rain, cold light", 0xFF60A5FA, 0xFFE2E8F0, 0xFF121A26, 0xFF080C12, RAIN),
            new Def("Gold Rush", "Rising gold sparks", 0xFFEAB308, 0xFFFEF08A, 0xFF221C08, 0xFF110E04, EMBERS),
    };

    /** Set by apply(). ACCENT is the main colour, ACCENT2 the highlight used for gradients and numbers. */
    public static int ACCENT, ACCENT2, BG_TOP, BG_BOT, SIDEBAR, SIDEBAR_BORDER, PANEL_BORDER, CARD_TOP, CARD_BOT, CARD_BORDER, TRACK, FIELD;
    public static int SCENE;

    public static final int TEXT = 0xFFF1F2F8;
    public static final int MUTED = 0xFF9096AE;
    public static final int GREEN = 0xFF34D399;
    public static final int RED = 0xFFF87171;

    static {
        apply(0);
    }

    private Theme() {}

    public static void apply(int idx) {
        Def d = THEMES[Math.floorMod(idx, THEMES.length)];
        ACCENT = d.accent();
        ACCENT2 = d.accent2();
        BG_TOP = d.bgTop();
        BG_BOT = d.bgBot();
        SCENE = d.scene();
        SIDEBAR = mix(BG_BOT, 0xFF000000, 0.25);
        SIDEBAR_BORDER = mix(BG_TOP, ACCENT, 0.18);
        PANEL_BORDER = mix(BG_TOP, ACCENT, 0.3);
        CARD_TOP = mix(BG_TOP, 0xFFFFFFFF, 0.07);
        CARD_BOT = mix(BG_BOT, 0xFFFFFFFF, 0.03);
        CARD_BORDER = mix(BG_TOP, ACCENT, 0.28);
        TRACK = mix(BG_TOP, 0xFFFFFFFF, 0.14);
        FIELD = mix(BG_BOT, 0xFF000000, 0.4);
    }

    public static int count() {
        return THEMES.length;
    }

    /** rgb with a new alpha (0-255). */
    public static int a(int rgb, int alpha) {
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }

    public static int mix(int c1, int c2, double t) {
        t = Math.max(0, Math.min(1, t));
        int al = (int) (((c1 >>> 24) & 255) * (1 - t) + ((c2 >>> 24) & 255) * t);
        int r = (int) (((c1 >> 16) & 255) * (1 - t) + ((c2 >> 16) & 255) * t);
        int g = (int) (((c1 >> 8) & 255) * (1 - t) + ((c2 >> 8) & 255) * t);
        int b = (int) ((c1 & 255) * (1 - t) + (c2 & 255) * t);
        return (al << 24) | (r << 16) | (g << 8) | b;
    }

    /** Left-to-right gradient. */
    public static void hGradient(GuiGraphics g, int x, int y, int w, int h, int c1, int c2) {
        int seg = Math.max(2, (w + 59) / 60);
        for (int i = 0; i < w; i += seg) {
            int sw = Math.min(seg, w - i);
            g.fill(x + i, y, x + i + sw, y + h, mix(c1, c2, w <= 1 ? 0 : (double) i / (w - 1)));
        }
    }

    /** Rectangle with a 1px border and clipped corners. Use opaque colours. */
    public static void box(GuiGraphics g, int x, int y, int w, int h, int border, int fill) {
        g.fill(x + 1, y, x + w - 1, y + h, border);
        g.fill(x, y + 1, x + w, y + h - 1, border);
        g.fill(x + 2, y + 1, x + w - 2, y + h - 1, fill);
        g.fill(x + 1, y + 2, x + w - 1, y + h - 2, fill);
    }

    public static void card(GuiGraphics g, int x, int y, int w, int h) {
        box(g, x, y, w, h, CARD_BORDER, CARD_BOT);
        g.fillGradient(x + 2, y + 2, x + w - 2, y + h - 2, CARD_TOP, CARD_BOT);
    }

    /** Animated background scene for the current theme, drawn inside the given rectangle. */
    public static void scene(GuiGraphics g, int x, int y, int w, int h) {
        if (SCENE == NONE || w < 20 || h < 20) return;
        long now = System.currentTimeMillis();
        for (int i = 0; i < 40; i++) {
            double seed = (i * 7919 % 1000) / 1000.0;
            double seed2 = (i * 104729 % 1000) / 1000.0;
            int px = x + 3 + (int) (seed * (w - 6));
            switch (SCENE) {
                case EMBERS -> {
                    double sp = 0.012 + seed2 * 0.02;
                    double prog = ((now * sp / h) + seed * 3) % 1.0;
                    int py = y + h - 3 - (int) (prog * (h - 6));
                    int sway = (int) (Math.sin(now / 900.0 + i) * 4);
                    int al = (int) (0x70 * Math.sin(prog * Math.PI));
                    g.fill(px + sway, py, px + sway + 2, py + 2, a(i % 3 == 0 ? ACCENT2 : ACCENT, Math.max(0, al)));
                }
                case STARS -> {
                    int py = y + 3 + (int) (seed2 * (h - 6));
                    int al = (int) (0x18 + 0x50 * (0.5 + 0.5 * Math.sin(now / 700.0 + i * 1.7)));
                    g.fill(px, py, px + 1, py + 1, a(i % 4 == 0 ? ACCENT2 : 0xFFFFFF, al));
                }
                case SNOW -> {
                    double sp = 0.006 + seed2 * 0.01;
                    double prog = ((now * sp / h) + seed * 5) % 1.0;
                    int py = y + 3 + (int) (prog * (h - 6));
                    int sway = (int) (Math.sin(now / 1200.0 + i) * 5);
                    g.fill(px + sway, py, px + sway + 2, py + 2, a(i % 2 == 0 ? ACCENT2 : 0xFFFFFF, 0x55));
                }
                case RAIN -> {
                    double sp = 0.03 + seed2 * 0.03;
                    double prog = ((now * sp / h) + seed * 7) % 1.0;
                    int py = y + 3 + (int) (prog * (h - 12));
                    g.fillGradient(px, py, px + 1, py + 7, a(ACCENT, 0x00), a(ACCENT, 0x50));
                }
                case FIREFLY -> {
                    int fx = px + (int) (Math.sin(now / 1600.0 + i * 2.1) * 10);
                    int fy = y + 3 + (int) (seed2 * (h - 6) + Math.cos(now / 1900.0 + i) * 8);
                    fx = Math.max(x + 1, Math.min(x + w - 3, fx));
                    fy = Math.max(y + 1, Math.min(y + h - 3, fy));
                    int al = (int) (0x20 + 0x70 * (0.5 + 0.5 * Math.sin(now / 500.0 + i * 1.3)));
                    g.fill(fx, fy, fx + 2, fy + 2, a(i % 3 == 0 ? ACCENT2 : ACCENT, al));
                }
                case BUBBLES -> {
                    double sp = 0.010 + seed2 * 0.014;
                    double prog = ((now * sp / h) + seed * 3) % 1.0;
                    int py = y + h - 4 - (int) (prog * (h - 8));
                    int sway = (int) (Math.sin(now / 1100.0 + i * 1.3) * 6);
                    int al = (int) (0x60 * Math.sin(prog * Math.PI));
                    int sz = 2 + (i % 3);
                    g.fill(px + sway, py, px + sway + sz, py + sz, a(i % 3 == 0 ? ACCENT2 : ACCENT, Math.max(0, al)));
                }
                case DRIFT -> {
                    double sp = 0.008 + seed2 * 0.012;
                    double prog = ((now * sp / w) + seed * 4) % 1.0;
                    int dx = x + 3 + (int) (prog * (w - 6));
                    int py = y + 3 + (int) (seed2 * (h - 6)) + (int) (Math.sin(now / 1400.0 + i) * 4);
                    int al = (int) (0x60 * Math.sin(prog * Math.PI));
                    g.fill(dx, py, dx + 2, py + 1, a(i % 2 == 0 ? ACCENT2 : ACCENT, Math.max(0, al)));
                }
                default -> {
                }
            }
        }
    }
}
