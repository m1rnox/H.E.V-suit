package ltown.hev_suit.client.managers;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-element HUD offsets. Each element is drawn at its normal spot plus an offset; the offset is
 * stored as a fraction of the screen size so it stays in the same place when the window or the
 * GUI scale changes. Bounds are recorded every frame by the HUD so the editor can hit-test them.
 */
public final class HudLayoutManager {
    public static final String HEALTH = "health";
    public static final String ARMOR = "armor";
    public static final String AMMO = "ammo";
    public static final String STATUS = "status";
    public static final String THERMOMETER = "thermometer";
    public static final String SLEEP = "sleep";

    public static final String[] ELEMENTS = {HEALTH, ARMOR, AMMO, STATUS, THERMOMETER, SLEEP};

    private static final File FILE = new File("config/hev_suit_hud_layout.json");
    private static final Gson GSON = new Gson();

    private static final Map<String, float[]> OFFSETS = new LinkedHashMap<>(); // {fx, fy}
    private static final Map<String, int[]> BOUNDS = new LinkedHashMap<>();   // {x1,y1,x2,y2} screen coords

    /** True while the editor screen is open: HUD shows every element with placeholders. */
    public static volatile boolean editing = false;

    private HudLayoutManager() {}

    public static String displayName(String id) {
        return switch (id) {
            case HEALTH -> "Здоровье";
            case ARMOR -> "Броня";
            case AMMO -> "Патроны";
            case STATUS -> "Статусы";
            case THERMOMETER -> "Градусник";
            case SLEEP -> "Сон";
            default -> id;
        };
    }

    public static int dx(String id, int screenW) {
        float[] o = OFFSETS.get(id);
        return o == null ? 0 : Math.round(o[0] * screenW);
    }

    public static int dy(String id, int screenH) {
        float[] o = OFFSETS.get(id);
        return o == null ? 0 : Math.round(o[1] * screenH);
    }

    public static void setOffsetPx(String id, int px, int py, int screenW, int screenH) {
        if (screenW <= 0 || screenH <= 0) return;
        OFFSETS.put(id, new float[]{px / (float) screenW, py / (float) screenH});
    }

    public static void reset(String id) {
        OFFSETS.remove(id);
    }

    public static void resetAll() {
        OFFSETS.clear();
    }

    public static void clearBounds() {
        BOUNDS.clear();
    }

    public static void recordBounds(String id, int x1, int y1, int x2, int y2) {
        BOUNDS.put(id, new int[]{Math.min(x1, x2), Math.min(y1, y2), Math.max(x1, x2), Math.max(y1, y2)});
    }

    public static int[] bounds(String id) {
        return BOUNDS.get(id);
    }

    public static Map<String, int[]> allBounds() {
        return BOUNDS;
    }

    public static void load() {
        OFFSETS.clear();
        if (!FILE.exists()) return;
        try (FileReader r = new FileReader(FILE)) {
            JsonObject o = GSON.fromJson(r, JsonObject.class);
            if (o == null) return;
            for (String id : ELEMENTS) {
                if (o.has(id) && o.get(id).isJsonObject()) {
                    JsonObject e = o.getAsJsonObject(id);
                    OFFSETS.put(id, new float[]{e.get("x").getAsFloat(), e.get("y").getAsFloat()});
                }
            }
        } catch (Exception e) {
            System.err.println("[HEV] Failed to load HUD layout: " + e);
        }
    }

    public static void save() {
        JsonObject o = new JsonObject();
        for (Map.Entry<String, float[]> en : OFFSETS.entrySet()) {
            JsonObject e = new JsonObject();
            e.addProperty("x", en.getValue()[0]);
            e.addProperty("y", en.getValue()[1]);
            o.add(en.getKey(), e);
        }
        try {
            File parent = FILE.getParentFile();
            if (parent != null) parent.mkdirs();
            try (FileWriter w = new FileWriter(FILE)) {
                GSON.toJson(o, w);
            }
        } catch (IOException e) {
            System.err.println("[HEV] Failed to save HUD layout: " + e);
        }
    }
}
