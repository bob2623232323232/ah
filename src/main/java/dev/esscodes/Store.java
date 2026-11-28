package dev.esscodes;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Tiny JSON persistence helper. Everything lives in .minecraft/config/esscodes/. */
final class Store {
    static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private Store() {}

    static Path dir() {
        Path p = FabricLoader.getInstance().getConfigDir().resolve("esscodes");
        try {
            Files.createDirectories(p);
        } catch (Exception ignored) {
        }
        return p;
    }

    static <T> T load(String name, Type type, T fallback) {
        try {
            Path f = dir().resolve(name);
            if (!Files.exists(f)) return fallback;
            T v = GSON.fromJson(Files.readString(f), type);
            return v == null ? fallback : v;
        } catch (Exception e) {
            return fallback;
        }
    }

    /** One background thread does all file writes, so a big save never stalls a frame and writes stay in order. */
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "esscodes-io");
        t.setDaemon(true);
        return t;
    });

    private static void write(Path f, String json) {
        try {
            Files.writeString(f, json);
        } catch (Exception ignored) {
        }
    }

    /** Fire-and-forget save. The JSON is built here (so the data can't change under it), the disk write happens off-thread. */
    static void saveAsync(String name, Object value) {
        try {
            Path f = dir().resolve(name);
            String json = GSON.toJson(value);
            IO.execute(() -> write(f, json));
        } catch (Exception ignored) {
        }
    }

    /** Save and wait until it is on disk. Use on shutdown. */
    static void save(String name, Object value) {
        try {
            Path f = dir().resolve(name);
            String json = GSON.toJson(value);
            IO.submit(() -> write(f, json)).get(5, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }
}
