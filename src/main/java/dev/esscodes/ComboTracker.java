package dev.esscodes;

import com.google.gson.reflect.TypeToken;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/**
 * Hit combo tracker. A combo is consecutive hits on living entities with no gap longer than the timeout
 * and without you taking damage in between.
 */
public final class ComboTracker {
    public static final class Saved {
        public int best;
        public long totalHits;
        public List<Integer> recent = new ArrayList<>();
    }

    private static int current;
    private static int best;
    private static long totalHits;
    private static long comboStart;
    private static long lastHit;
    private static int prevHurt;
    private static List<Integer> recent = new ArrayList<>();

    private ComboTracker() {}

    public static synchronized void load() {
        Saved s = Store.load("combo.json", new TypeToken<Saved>() {}.getType(), new Saved());
        best = s.best;
        totalHits = s.totalHits;
        recent = new ArrayList<>(s.recent);
    }

    public static synchronized void save() {
        Saved s = new Saved();
        s.best = best;
        s.totalHits = totalHits;
        s.recent = recent;
        Store.save("combo.json", s);
    }

    public static synchronized void hit() {
        long now = System.currentTimeMillis();
        if (current > 0 && now - lastHit > Config.get().comboTimeoutMs) endCombo();
        if (current == 0) comboStart = now;
        current++;
        totalHits++;
        lastHit = now;
        if (current > best) best = current;
    }

    public static synchronized void tick(Minecraft mc) {
        if (mc.player == null) {
            prevHurt = 0;
            return;
        }
        int hurt = mc.player.hurtTime;
        if (hurt > 0 && prevHurt == 0) endCombo();
        prevHurt = hurt;
        if (current > 0 && System.currentTimeMillis() - lastHit > Config.get().comboTimeoutMs) endCombo();
    }

    private static void endCombo() {
        if (current >= 2) {
            recent.add(0, current);
            while (recent.size() > 10) recent.remove(recent.size() - 1);
            save();
        }
        current = 0;
    }

    public static synchronized void resetBest() {
        best = 0;
        totalHits = 0;
        recent.clear();
        save();
    }

    public static synchronized int current() {
        return current;
    }

    public static synchronized int best() {
        return best;
    }

    public static synchronized long totalHits() {
        return totalHits;
    }

    public static synchronized List<Integer> recent() {
        return new ArrayList<>(recent);
    }

    /** Hits per second for the running combo. */
    public static synchronized double cps() {
        if (current < 2) return 0;
        double secs = Math.max(0.1, (lastHit - comboStart) / 1000.0);
        return (current - 1) / secs;
    }

    /** 0..1, how much of the combo window is left. */
    public static synchronized double timeLeft() {
        if (current == 0) return 0;
        long left = Config.get().comboTimeoutMs - (System.currentTimeMillis() - lastHit);
        return Math.max(0, Math.min(1, left / (double) Config.get().comboTimeoutMs));
    }
}
