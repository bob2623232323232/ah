package dev.esscodes;

import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Type;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Sends "/bal <name>" for each teammate in turn, reads the reply and keeps their balance history. */
public final class TeamTracker {
    public static final class P {
        public long t;
        public double v;

        public P() {}

        P(long t, double v) {
            this.t = t;
            this.v = v;
        }
    }

    private static Map<String, List<P>> hist = new HashMap<>();
    private static String pending;
    private static long pendingAt, nextAt, lastSave;
    private static boolean dirty;
    private static int cursor;
    public static volatile String status = "Add a teammate to start";

    private TeamTracker() {}

    public static void load() {
        Type type = new TypeToken<HashMap<String, List<P>>>() {}.getType();
        hist = Store.load("team.json", type, new HashMap<>());
    }

    public static void save() {
        Store.save("team.json", hist);
    }

    private static String key(String n) {
        return n.toLowerCase(Locale.ROOT);
    }

    public static List<String> members() {
        return Config.get().teammates;
    }

    public static void add(String name) {
        name = name == null ? "" : name.trim();
        if (!name.matches("[A-Za-z0-9_]{2,16}")) {
            status = "That isn't a valid player name";
            return;
        }
        for (String n : members()) if (n.equalsIgnoreCase(name)) return;
        members().add(name);
        Config.save();
        nextAt = 0;
        status = "Added " + name;
    }

    public static void remove(String name) {
        members().removeIf(n -> n.equalsIgnoreCase(name));
        hist.remove(key(name));
        Config.save();
        save();
    }

    public static void refreshNow() {
        nextAt = 0;
    }

    public static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (dirty && now - lastSave > 20_000) {
            Store.saveAsync("team.json", hist);
            dirty = false;
            lastSave = now;
        }
        if (mc.player == null) return;
        List<String> m = members();
        if (m.isEmpty()) return;
        if (pending != null && now - pendingAt > 6000) {
            status = "No reply for " + pending + " - check the command / regex";
            pending = null;
        }
        if (pending != null || now < nextAt) return;
        // stay out of the way of our own /bal so the replies don't get mixed up
        if (Config.get().balEnabled && BalanceTracker.secondsUntilNext() <= 2) return;
        String name = m.get(Math.floorMod(cursor++, m.size()));
        String cmd = Config.get().teamBalCommand.replace("{name}", name).trim();
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        mc.player.connection.sendCommand(cmd);
        pending = name;
        pendingAt = now;
        nextAt = now + Math.max(5, Config.get().teamIntervalSeconds) * 1000L / m.size();
    }

    /** Returns true if the line was a teammate's balance and should be hidden. */
    public static boolean onChat(String s) {
        if (pending == null) return false;
        Config c = Config.get();
        if (c.teamRequireName && !s.toLowerCase(Locale.ROOT).contains(key(pending))) return false;
        Matcher m;
        try {
            m = Pattern.compile(c.balRegex).matcher(s);
        } catch (Exception e) {
            return false;
        }
        if (!m.find()) return false;
        double v;
        try {
            v = Double.parseDouble(m.group(1).replace(",", ""));
        } catch (Exception e) {
            return false;
        }
        List<P> h = hist.computeIfAbsent(key(pending), k -> new ArrayList<>());
        if (h.isEmpty() || h.get(h.size() - 1).v != v) h.add(new P(System.currentTimeMillis(), v));
        if (h.size() > 5000) h.remove(0);
        status = "Updated " + pending;
        pending = null;
        dirty = true;
        return c.hideBalReply;
    }

    public static boolean has(String n) {
        List<P> h = hist.get(key(n));
        return h != null && !h.isEmpty();
    }

    public static double current(String n) {
        List<P> h = hist.get(key(n));
        return h == null || h.isEmpty() ? 0 : h.get(h.size() - 1).v;
    }

    public static long firstTime(String n) {
        List<P> h = hist.get(key(n));
        return h == null || h.isEmpty() ? Long.MAX_VALUE : h.get(0).t;
    }

    /** Balance at time t, drawn as a straight line between the two readings around it. */
    public static double lerp(String n, long t) {
        List<P> h = hist.get(key(n));
        if (h == null || h.isEmpty()) return 0;
        int lo = 0, hi = h.size() - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (h.get(mid).t <= t) {
                ans = mid;
                lo = mid + 1;
            } else hi = mid - 1;
        }
        if (ans < 0) return h.get(0).v;
        if (ans >= h.size() - 1) return h.get(ans).v;
        P a = h.get(ans), b = h.get(ans + 1);
        if (b.t <= a.t) return a.v;
        return a.v + (b.v - a.v) * (double) (t - a.t) / (b.t - a.t);
    }

    /** Balance at time t (the first known value is used for times before tracking started). */
    public static double at(String n, long t) {
        List<P> h = hist.get(key(n));
        if (h == null || h.isEmpty()) return 0;
        int lo = 0, hi = h.size() - 1, ans = 0;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (h.get(mid).t <= t) {
                ans = mid;
                lo = mid + 1;
            } else hi = mid - 1;
        }
        return h.get(ans).v;
    }
}
