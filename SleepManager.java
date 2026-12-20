package ltown.hev_suit.client.managers;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.entity.player.Player;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;

/**
 * Tracks how long the player has been awake (in game ticks, 24000 = one Minecraft day).
 * Sleeping in a bed long enough resets it. Saved per world / server so it survives restarts.
 */
public final class SleepManager {
    public static final long TICKS_PER_DAY = 24000L;
    /** After this much time without sleep the screen starts turning red. */
    public static final long TIRED_AFTER = 2 * TICKS_PER_DAY;
    /** At this point the red covers the whole screen. */
    public static final long FULL_RED_AT = 4 * TICKS_PER_DAY;

    private static final File FILE = new File("config/hev_suit_sleep.json");
    private static final Gson GSON = new Gson();

    private static long awakeTicks = 0L;
    private static String worldKey = null;
    private static int saveTimer = 0;
    private static boolean wasAlive = true;

    private SleepManager() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(SleepManager::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            save();
            worldKey = null;
        });
    }

    public static long getAwakeTicks() {
        return awakeTicks;
    }

    /** 1 = fully rested, 0 = two days without sleep. */
    public static float getEnergy() {
        return 1f - Math.min(1f, awakeTicks / (float) TIRED_AFTER);
    }

    /** 0 = no red, 1 = whole screen is red. */
    public static float getRedIntensity() {
        if (awakeTicks <= TIRED_AFTER) return 0f;
        return Math.min(1f, (awakeTicks - TIRED_AFTER) / (float) (FULL_RED_AT - TIRED_AFTER));
    }

    public static void setAwakeTicks(long ticks) {
        awakeTicks = Math.max(0L, ticks);
        save();
    }

    private static void tick(Minecraft client) {
        Player player = client.player;
        if (player == null || client.level == null) return;

        String key = currentWorldKey(client);
        if (worldKey == null || !worldKey.equals(key)) {
            worldKey = key;
            awakeTicks = load(key);
        }

        if (client.isPaused()) return;

        boolean alive = player.isAlive();
        if (!alive && wasAlive) {
            // a fresh respawn starts rested, like vanilla's "time since rest" statistic
            awakeTicks = 0L;
        }
        wasAlive = alive;

        if (player.isSleeping()) {
            if (player.getSleepTimer() >= 100) {
                awakeTicks = 0L; // slept long enough
            }
        } else if (alive) {
            awakeTicks++;
        }

        if (++saveTimer >= 600) {
            saveTimer = 0;
            save();
        }
    }

    private static String currentWorldKey(Minecraft client) {
        if (client.getSingleplayerServer() != null) {
            return "sp:" + client.getSingleplayerServer().getWorldData().getLevelName();
        }
        ServerData data = client.getCurrentServer();
        if (data != null) return "mp:" + data.ip;
        return "unknown";
    }

    private static JsonObject readAll() {
        if (!FILE.exists()) return new JsonObject();
        try (FileReader r = new FileReader(FILE)) {
            JsonObject o = GSON.fromJson(r, JsonObject.class);
            return o == null ? new JsonObject() : o;
        } catch (Exception e) {
            return new JsonObject();
        }
    }

    private static long load(String key) {
        JsonObject all = readAll();
        try {
            return all.has(key) ? all.get(key).getAsLong() : 0L;
        } catch (Exception e) {
            return 0L;
        }
    }

    private static void save() {
        if (worldKey == null) return;
        JsonObject all = readAll();
        all.addProperty(worldKey, awakeTicks);
        try {
            File parent = FILE.getParentFile();
            if (parent != null) parent.mkdirs();
            try (FileWriter w = new FileWriter(FILE)) {
                GSON.toJson(all, w);
            }
        } catch (IOException e) {
            System.err.println("[HEV] Failed to save sleep data: " + e);
        }
    }
}
