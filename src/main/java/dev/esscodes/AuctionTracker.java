package dev.esscodes;

import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.lang.reflect.Type;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads every listing visible in the /ah menu (any container whose title contains Config.ahTitle)
 * and keeps a price history per item. Flip through pages and everything you see gets recorded.
 */
public final class AuctionTracker {
    public static final class Sale {
        public double price;
        public String seller = "?";
        public String expires = "";
        public long t;
    }

    public static final class Item {
        public String name;
        /** Registry id of the item (e.g. minecraft:diamond_sword), saved so the icon survives a restart. */
        public String id;
        public List<Sale> seen = new ArrayList<>();
    }

    public record Stats(String name, int seen, double typical, double low, double high, double trendPct,
                        double cheapestNow, int upNow, long lastSeen) {}

    /** The same seller + price within this window counts as the same listing. */
    private static final long DEDUPE_MS = 6 * 3_600_000L;
    /** A listing counts as "up now" if it was on screen this recently. */
    private static final long LIVE_MS = 10 * 60_000L;
    private static final int MAX_PER_ITEM = 400;

    private static Map<String, Item> items = new LinkedHashMap<>();
    private static final Map<String, List<Sale>> live = new HashMap<>();
    private static final Map<String, ItemStack> icons = new HashMap<>();
    private static int ticks;
    private static boolean dirty;
    private static long lastSave;
    public static volatile String status = "Open /ah to start scanning";

    private AuctionTracker() {}

    public static void load() {
        Type type = new TypeToken<LinkedHashMap<String, Item>>() {}.getType();
        items = Store.load("auctions.json", type, new LinkedHashMap<>());
    }

    public static void save() {
        Store.save("auctions.json", items);
        dirty = false;
        lastSave = System.currentTimeMillis();
    }

    public static void clear() {
        items.clear();
        live.clear();
        save();
        status = "History cleared";
    }

    public static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (dirty && now - lastSave > 30_000) save();
        if (mc.player == null || !(mc.screen instanceof AbstractContainerScreen<?> s)) return;
        if (!isAuction(s)) return;
        if (++ticks % 5 != 0) return;
        scan(s.getMenu(), now);
    }

    private static void scan(AbstractContainerMenu menu, long now) {
        Config c = Config.get();
        Pattern pp, sp, tp;
        try {
            pp = Pattern.compile(c.ahPriceRegex);
            sp = Pattern.compile(c.ahSellerRegex);
            tp = Pattern.compile(c.ahTimeRegex);
        } catch (Exception e) {
            status = "Bad auction regex in Settings";
            return;
        }
        int found = 0;
        for (Slot slot : menu.slots) {
            if (slot.container instanceof Inventory) continue; // skip the player's own inventory
            ItemStack st = slot.getItem();
            if (st.isEmpty()) continue;
            double price = -1;
            String seller = "?", exp = "";
            for (String line : lore(st)) {
                if (price < 0) {
                    Matcher m = pp.matcher(line);
                    if (m.find()) price = parse(m.group(1));
                }
                if (seller.equals("?")) {
                    Matcher m = sp.matcher(line);
                    if (m.find()) seller = m.group(1);
                }
                if (exp.isEmpty()) {
                    Matcher m = tp.matcher(line);
                    if (m.find()) exp = m.group(1).trim();
                }
            }
            if (price <= 0) continue;
            String name = clean(st.getHoverName().getString());
            if (name.isEmpty()) continue;
            icons.put(name, st.copyWithCount(1));
            record(name, BuiltInRegistries.ITEM.getKey(st.getItem()).toString(), price, seller, exp, now);
            found++;
        }
        status = found > 0 ? "Scanned " + found + " listings on this page" : "In /ah but no prices found - check the price regex";
    }

    private static void record(String name, String id, double price, String seller, String exp, long now) {
        Item it = items.computeIfAbsent(name, k -> {
            Item n = new Item();
            n.name = k;
            return n;
        });
        if (id != null && !id.equals(it.id)) {
            it.id = id;
            dirty = true;
        }
        boolean dup = false;
        for (int i = it.seen.size() - 1; i >= 0; i--) {
            Sale s = it.seen.get(i);
            if (now - s.t > DEDUPE_MS) break;
            if (s.price == price && s.seller.equalsIgnoreCase(seller)) {
                dup = true;
                break;
            }
        }
        if (!dup) {
            Sale s = new Sale();
            s.price = price;
            s.seller = seller;
            s.expires = exp;
            s.t = now;
            it.seen.add(s);
            if (it.seen.size() > MAX_PER_ITEM) it.seen.remove(0);
            dirty = true;
        }
        List<Sale> l = live.computeIfAbsent(name, k -> new ArrayList<>());
        Sale hit = null;
        for (Sale s : l) if (s.price == price && s.seller.equalsIgnoreCase(seller)) hit = s;
        if (hit == null) {
            hit = new Sale();
            hit.price = price;
            hit.seller = seller;
            l.add(hit);
        }
        hit.expires = exp;
        hit.t = now;
    }

    private static List<String> lore(ItemStack st) {
        List<String> out = new ArrayList<>();
        ItemLore l = st.get(DataComponents.LORE);
        if (l != null) for (Component c : l.lines()) out.add(c.getString());
        return out;
    }

    private static String clean(String s) {
        return s.replaceAll("\u00a7.", "").trim();
    }

    static double parse(String s) {
        s = s.toLowerCase(Locale.ROOT).replace(",", "").trim();
        double mul = 1;
        if (s.endsWith("k")) mul = 1e3;
        else if (s.endsWith("m")) mul = 1e6;
        else if (s.endsWith("b")) mul = 1e9;
        if (mul != 1) s = s.substring(0, s.length() - 1);
        try {
            return Double.parseDouble(s) * mul;
        } catch (Exception e) {
            return -1;
        }
    }

    public static boolean isAuction(AbstractContainerScreen<?> s) {
        String want = Config.get().ahTitle.toLowerCase(Locale.ROOT);
        return !want.isBlank() && s.getTitle().getString().toLowerCase(Locale.ROOT).contains(want);
    }

    private static String pKey;
    private static Pattern pCache;
    private static final Map<String, Double> typical = new HashMap<>();
    private static long typicalAt;

    /** How far this listing's price is from the item's typical price, in %. Negative = cheaper. NaN if unknown. */
    public static double dealPct(ItemStack st) {
        String rx = Config.get().ahPriceRegex;
        if (!rx.equals(pKey)) {
            pKey = rx;
            try {
                pCache = Pattern.compile(rx);
            } catch (Exception e) {
                pCache = null;
            }
        }
        if (pCache == null) return Double.NaN;
        double price = -1;
        for (String line : lore(st)) {
            Matcher m = pCache.matcher(line);
            if (m.find()) {
                price = parse(m.group(1));
                break;
            }
        }
        if (price <= 0) return Double.NaN;
        long now = System.currentTimeMillis();
        if (now - typicalAt > 2000) {
            typicalAt = now;
            typical.clear();
            for (Item it : items.values()) {
                if (it.seen.size() < 3) continue;
                double[] p = new double[it.seen.size()];
                for (int i = 0; i < p.length; i++) p[i] = it.seen.get(i).price;
                typical.put(it.name, median(p));
            }
        }
        Double t = typical.get(clean(st.getHoverName().getString()));
        if (t == null || t <= 0) return Double.NaN;
        return (price - t) / t * 100;
    }

    private static final Map<String, Double> worthCache = new HashMap<>();
    private static long worthAt;

    /** Median of every price recorded for this item name (one sighting is enough). NaN if it was never seen in /ah. */
    public static double worth(ItemStack st) {
        long now = System.currentTimeMillis();
        if (now - worthAt > 2000) {
            worthAt = now;
            worthCache.clear();
            for (Item it : items.values()) {
                if (it.seen.isEmpty()) continue;
                double[] p = new double[it.seen.size()];
                for (int i = 0; i < p.length; i++) p[i] = it.seen.get(i).price;
                worthCache.put(it.name, median(p));
            }
        }
        Double v = worthCache.get(clean(st.getHoverName().getString()));
        return v == null ? Double.NaN : v;
    }

    // ------------------------------------------------------------------ queries for the UI

    /** The item's icon: the real stack if it was seen this session, otherwise rebuilt from the saved item id. */
    public static ItemStack icon(String name) {
        ItemStack st = icons.get(name);
        if (st != null) return st;
        Item it = items.get(name);
        if (it == null || it.id == null) return null;
        Identifier key = Identifier.tryParse(it.id);
        if (key == null) return null;
        var item = BuiltInRegistries.ITEM.getOptional(key);
        if (item.isEmpty()) return null;
        st = new ItemStack(item.get());
        icons.put(name, st);
        return st;
    }

    public static List<Sale> sales(String name) {
        Item it = items.get(name);
        return it == null ? List.of() : new ArrayList<>(it.seen);
    }

    /** Listings on screen in the last 10 minutes, cheapest first. */
    public static List<Sale> liveList(String name) {
        List<Sale> l = live.get(name);
        if (l == null) return List.of();
        long now = System.currentTimeMillis();
        l.removeIf(s -> now - s.t > LIVE_MS);
        List<Sale> out = new ArrayList<>(l);
        out.sort(Comparator.comparingDouble(s -> s.price));
        return out;
    }

    public static Stats stats(String name) {
        Item it = items.get(name);
        if (it == null || it.seen.isEmpty()) return null;
        List<Sale> s = it.seen;
        double[] p = new double[s.size()];
        double low = Double.MAX_VALUE, high = 0;
        for (int i = 0; i < p.length; i++) {
            p[i] = s.get(i).price;
            low = Math.min(low, p[i]);
            high = Math.max(high, p[i]);
        }
        double trend = Double.NaN;
        if (p.length >= 4) {
            int half = p.length / 2;
            double old = median(Arrays.copyOfRange(p, 0, half));
            double neu = median(Arrays.copyOfRange(p, half, p.length));
            if (old > 0) trend = (neu - old) / old * 100;
        }
        List<Sale> lv = liveList(name);
        return new Stats(name, p.length, median(p), low, high, trend,
                lv.isEmpty() ? -1 : lv.get(0).price, lv.size(), s.get(s.size() - 1).t);
    }

    /** sort: 0 popular, 1 cheapest, 2 priciest, 3 rising, 4 newest. */
    public static List<Stats> list(String search, int sort, boolean watchOnly) {
        String q = search == null ? "" : search.toLowerCase(Locale.ROOT).trim();
        Set<String> watch = new HashSet<>(Config.get().watchlist);
        List<Stats> out = new ArrayList<>();
        for (Item it : items.values()) {
            if (watchOnly && !watch.contains(it.name)) continue;
            if (!q.isEmpty() && !it.name.toLowerCase(Locale.ROOT).contains(q) && !sellerMatch(it, q)) continue;
            Stats st = stats(it.name);
            if (st != null) out.add(st);
        }
        Comparator<Stats> cmp = switch (sort) {
            case 1 -> Comparator.comparingDouble(Stats::typical);
            case 2 -> Comparator.comparingDouble(Stats::typical).reversed();
            case 3 -> Comparator.comparingDouble((Stats x) -> Double.isNaN(x.trendPct()) ? -1e9 : x.trendPct()).reversed();
            case 4 -> Comparator.comparingLong(Stats::lastSeen).reversed();
            default -> Comparator.comparingInt(Stats::seen).reversed();
        };
        out.sort(cmp);
        return out;
    }

    private static boolean sellerMatch(Item it, String q) {
        for (Sale s : it.seen) if (s.seller.toLowerCase(Locale.ROOT).contains(q)) return true;
        return false;
    }

    public static boolean watching(String name) {
        return Config.get().watchlist.contains(name);
    }

    public static void toggleWatch(String name) {
        List<String> w = Config.get().watchlist;
        if (!w.remove(name)) w.add(name);
        Config.save();
    }

    private static double median(double[] v) {
        if (v.length == 0) return 0;
        double[] c = v.clone();
        Arrays.sort(c);
        int m = c.length / 2;
        return c.length % 2 == 1 ? c[m] : (c[m - 1] + c[m]) / 2;
    }
}
