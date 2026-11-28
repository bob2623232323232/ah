package dev.esscodes;

import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Collects candidate codes (from chat and URLs), tests each one by running the redeem command,
 * reads the chat reply, and posts only codes that actually worked to Discord.
 */
public final class CodeManager {
    public enum Status { QUEUED, TESTING, WORKING, INVALID, UNKNOWN }

    public static final class Entry {
        public String code;
        public String source;
        public String reply = "";
        public Status status = Status.QUEUED;
        public long foundAt;
        public long testedAt;
    }

    private static List<Entry> entries = new ArrayList<>();
    private static final Deque<Entry> queue = new ArrayDeque<>();
    private static Entry pending;
    private static long pendingDeadline;
    private static long nextSend;
    private static String cachedRegex;
    private static Pattern cachedPattern;

    private CodeManager() {}

    public static synchronized void load() {
        List<Entry> loaded = Store.load("codes.json", new TypeToken<List<Entry>>() {}.getType(), new ArrayList<Entry>());
        entries = new ArrayList<>(loaded);
        queue.clear();
        for (Entry e : entries) {
            if (e.status == Status.QUEUED || e.status == Status.TESTING) {
                e.status = Status.QUEUED;
                queue.add(e);
            }
        }
    }

    public static synchronized void save() {
        Store.save("codes.json", entries);
    }

    public static synchronized List<Entry> snapshot() {
        return new ArrayList<>(entries);
    }

    public static synchronized int queueSize() {
        return queue.size();
    }

    public static synchronized int count(Status s) {
        int n = 0;
        for (Entry e : entries) if (e.status == s) n++;
        return n;
    }

    /** Adds a code if we haven't seen it. Returns true if it was new. */
    public static synchronized boolean submit(String code, String source) {
        code = code.trim();
        if (code.isEmpty()) return false;
        for (Entry e : entries) if (e.code.equalsIgnoreCase(code)) return false;
        Entry e = new Entry();
        e.code = code;
        e.source = source;
        e.foundAt = System.currentTimeMillis();
        entries.add(e);
        while (entries.size() > 500) entries.remove(0);
        queue.add(e);
        save();
        return true;
    }

    /** Re-test an existing code (e.g. from the UI). */
    public static synchronized void retest(Entry e) {
        if (e.status == Status.TESTING || queue.contains(e)) return;
        e.status = Status.QUEUED;
        queue.add(e);
        save();
    }

    public static synchronized void clearFinished() {
        entries.removeIf(e -> e.status == Status.INVALID || e.status == Status.UNKNOWN);
        save();
    }

    // ------------------------------------------------------------------

    public static synchronized void tick(Minecraft mc) {
        Config c = Config.get();
        long now = System.currentTimeMillis();

        if (pending != null && now > pendingDeadline) {
            finish(Status.UNKNOWN, "No recognizable reply");
        }
        if (pending != null || queue.isEmpty() || !c.autoRedeem) return;
        if (mc.player == null || mc.getConnection() == null) return;
        if (now < nextSend) return;

        Entry e = queue.poll();
        pending = e;
        e.status = Status.TESTING;
        pendingDeadline = now + c.replyTimeoutSeconds * 1000L;
        nextSend = now + c.redeemDelaySeconds * 1000L;

        String cmd = c.redeemCommand.contains("{code}") ? c.redeemCommand.replace("{code}", e.code) : c.redeemCommand + " " + e.code;
        if (cmd.startsWith("/")) cmd = cmd.substring(1);
        mc.getConnection().sendCommand(cmd);
    }

    /** Called for every incoming game chat message. */
    public static synchronized void onChat(String msg) {
        Config c = Config.get();
        String low = msg.toLowerCase();

        if (pending != null) {
            if (containsAny(low, c.failPhrases)) {
                finish(Status.INVALID, msg);
                return;
            }
            if (containsAny(low, c.successPhrases)) {
                finish(Status.WORKING, msg);
                return;
            }
        }

        if (containsAny(low, c.chatTriggerWords)) {
            for (String code : extract(msg)) submit(code, "chat");
        }
    }

    private static void finish(Status s, String reply) {
        Entry e = pending;
        pending = null;
        if (e == null) return;
        e.status = s;
        e.reply = reply == null ? "" : reply;
        e.testedAt = System.currentTimeMillis();
        save();
        if (s == Status.WORKING) Discord.postCode(e.code, e.source);
    }

    private static boolean containsAny(String low, List<String> parts) {
        for (String p : parts) {
            if (!p.isBlank() && low.contains(p.toLowerCase())) return true;
        }
        return false;
    }

    private static Pattern pattern() {
        String r = Config.get().codeRegex;
        if (!r.equals(cachedRegex)) {
            try {
                cachedPattern = Pattern.compile(r);
            } catch (Exception ex) {
                cachedPattern = Pattern.compile("\\b[A-Z0-9]{5,20}\\b");
            }
            cachedRegex = r;
        }
        return cachedPattern;
    }

    /** Pulls code-shaped tokens out of text. Needs a digit, or to be all caps and 6+ chars, to cut noise. */
    public static List<String> extract(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = pattern().matcher(text);
        while (m.find()) {
            String t = m.groupCount() >= 1 && m.group(1) != null ? m.group(1) : m.group();
            boolean digit = t.chars().anyMatch(Character::isDigit);
            boolean caps = t.length() >= 6 && t.equals(t.toUpperCase());
            if ((digit || caps) && !out.contains(t)) out.add(t);
        }
        return out;
    }
}
