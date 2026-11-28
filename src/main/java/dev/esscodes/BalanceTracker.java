package dev.esscodes;

import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;

import java.time.ZoneId;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Runs /bal on a timer, reads the reply, and keeps a history for the graph and stat cards. */
public final class BalanceTracker {
    public static final class Point {
        public long t;
        public double v;

        public Point() {}

        public Point(long t, double v) {
            this.t = t;
            this.v = v;
        }
    }

    private static List<Point> history = new ArrayList<>();
    private static double current = Double.NaN;
    private static double sessionBase = Double.NaN;
    private static boolean expecting;
    private static long expectUntil;
    private static long nextAt;
    private static long lastSave;
    private static boolean dirty;
    private static String cachedRegex;
    private static Pattern cachedPattern;

    private BalanceTracker() {}

    public static synchronized void load() {
        history = new ArrayList<>(Store.load("balance.json", new TypeToken<List<Point>>() {}.getType(), new ArrayList<Point>()));
        if (!history.isEmpty()) current = history.get(history.size() - 1).v;
    }

    public static synchronized void save() {
        Store.save("balance.json", history);
        dirty = false;
    }

    public static void refreshNow() {
        nextAt = 0;
    }

    public static synchronized void tick(Minecraft mc) {
        Config c = Config.get();
        long now = System.currentTimeMillis();
        if (dirty && now - lastSave > 60_000) {
            Store.saveAsync("balance.json", history);
            dirty = false;
            lastSave = now;
        }
        if (!c.balEnabled || mc.player == null || mc.getConnection() == null) return;
        if (expecting && now > expectUntil) expecting = false;
        if (!expecting && now >= nextAt) {
            String cmd = c.balCommand.startsWith("/") ? c.balCommand.substring(1) : c.balCommand;
            expecting = true;
            expectUntil = now + 5000;
            nextAt = now + Math.max(5, c.balIntervalSeconds) * 1000L;
            mc.getConnection().sendCommand(cmd);
        }
    }

    /** Returns true if this message was our /bal reply and should be hidden from chat. */
    public static synchronized boolean onChat(String msg) {
        if (!expecting) return false;
        Config c = Config.get();
        if (!c.balRegex.equals(cachedRegex)) {
            try {
                cachedPattern = Pattern.compile(c.balRegex);
            } catch (Exception e) {
                cachedPattern = Pattern.compile("\\$([0-9][0-9,]*(?:\\.[0-9]+)?)");
            }
            cachedRegex = c.balRegex;
        }
        Matcher m = cachedPattern.matcher(msg);
        if (!m.find()) return false;
        try {
            double v = Double.parseDouble(m.group(1).replace(",", ""));
            record(v);
            expecting = false;
            return c.hideBalReply;
        } catch (Exception e) {
            return false;
        }
    }

    private static void record(double v) {
        long now = System.currentTimeMillis();
        current = v;
        if (Double.isNaN(sessionBase)) sessionBase = v;
        Point last = history.isEmpty() ? null : history.get(history.size() - 1);
        if (last == null || last.v != v || now - last.t > 300_000) {
            history.add(new Point(now, v));
            if (history.size() > 20_000) history.subList(0, history.size() - 20_000).clear();
            dirty = true;
        }
    }

    // ---- reads for the UI ----

    public static synchronized boolean hasData() {
        return !Double.isNaN(current);
    }

    public static synchronized double current() {
        return current;
    }

    public static synchronized long secondsUntilNext() {
        return Math.max(0, (nextAt - System.currentTimeMillis()) / 1000);
    }

    private static double valueAt(long t) {
        if (history.isEmpty()) return Double.NaN;
        int lo = 0, hi = history.size() - 1, ans = 0;
        while (lo <= hi) {
            int m = (lo + hi) >>> 1;
            if (history.get(m).t <= t) {
                ans = m;
                lo = m + 1;
            } else hi = m - 1;
        }
        return history.get(ans).v;
    }

    public static synchronized double deltaSince(long t) {
        if (Double.isNaN(current)) return 0;
        double base = valueAt(t);
        return Double.isNaN(base) ? 0 : current - base;
    }

    public static synchronized double pct24h() {
        if (Double.isNaN(current)) return 0;
        double base = valueAt(System.currentTimeMillis() - 86_400_000L);
        if (Double.isNaN(base) || base == 0) return 0;
        return (current - base) / Math.abs(base) * 100.0;
    }

    public static synchronized double today() {
        long start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        return deltaSince(start);
    }

    public static synchronized double lastHour() {
        return deltaSince(System.currentTimeMillis() - 3_600_000L);
    }

    public static synchronized double session() {
        if (Double.isNaN(current) || Double.isNaN(sessionBase)) return 0;
        return current - sessionBase;
    }

    public static synchronized List<Point> range(long fromMs) {
        List<Point> out = new ArrayList<>();
        for (Point p : history) if (p.t >= fromMs) out.add(p);
        if (!history.isEmpty() && (out.isEmpty() || out.get(0).t > fromMs)) {
            // carry the value that was active at the start of the window so the line doesn't begin late
            Point first = new Point(fromMs, valueAt(fromMs));
            if (fromMs >= history.get(0).t) out.add(0, first);
        }
        if (!out.isEmpty()) out.add(new Point(System.currentTimeMillis(), current));
        return out;
    }

    // ---- formatting ----

    public static String money(double v) {
        String s = String.format("%,.0f", Math.abs(v));
        return (v < 0 ? "-$" : "$") + s;
    }

    public static String signed(double v) {
        return (v >= 0 ? "+" : "-") + "$" + String.format("%,.0f", Math.abs(v));
    }

    public static String compact(double v) {
        double a = Math.abs(v);
        String sign = v < 0 ? "-" : "";
        if (a >= 1_000_000_000) return sign + "$" + String.format("%.1fB", a / 1_000_000_000);
        if (a >= 1_000_000) return sign + "$" + String.format("%.1fM", a / 1_000_000);
        if (a >= 1_000) return sign + "$" + String.format("%.1fK", a / 1_000);
        return sign + "$" + String.format("%.0f", a);
    }
}
