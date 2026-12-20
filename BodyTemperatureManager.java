package ltown.hev_suit.client.managers;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Client-side body temperature model that drives the thermometer on the HUD.
 *
 * The world around the player gives an "ambient" temperature in degrees C (biome, time of day,
 * rain, altitude, shelter, nearby heat sources, water, fire, powder snow). The body slowly drifts
 * towards a target derived from that ambient value. Taking damage adds an adrenaline spike that
 * warms the body for a while and then fades out.
 */
public final class BodyTemperatureManager {
    public static final float NORMAL = 36.6f;
    public static final float MIN_DISPLAY = 34.0f;
    public static final float MAX_DISPLAY = 40.0f;

    private static float body = NORMAL;
    private static float adrenaline = 0f;      // extra degrees from being hurt
    private static float ambient = 20f;
    private static float nearbyHeat = 0f;      // cached result of the heat-source scan
    private static boolean sheltered = false;
    private static int scanTimer = 0;
    private static int lastHurtTime = 0;
    private static float lastHealth = -1f;

    private BodyTemperatureManager() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(BodyTemperatureManager::tick);
    }

    public static float getBodyTemperature() {
        return body;
    }

    public static float getAmbient() {
        return ambient;
    }

    public static boolean isSheltered() {
        return sheltered;
    }

    /** 0..1 fill level for the thermometer gauge. */
    public static float getFill() {
        float f = (body - MIN_DISPLAY) / (MAX_DISPLAY - MIN_DISPLAY);
        return Math.max(0f, Math.min(1f, f));
    }

    private static void tick(Minecraft client) {
        Player player = client.player;
        Level level = client.level;
        if (player == null || level == null) {
            body = NORMAL;
            adrenaline = 0f;
            lastHealth = -1f;
            lastHurtTime = 0;
            return;
        }
        if (client.isPaused()) return;

        if (!player.isAlive()) {
            body = NORMAL;
            adrenaline = 0f;
            lastHealth = -1f;
            return;
        }

        // --- adrenaline: being hit warms you up ---
        float health = player.getHealth();
        boolean hurt = player.hurtTime > lastHurtTime && player.hurtTime > 0;
        if (lastHealth >= 0 && health < lastHealth - 0.01f) hurt = true;
        if (hurt) {
            adrenaline = Math.min(1.8f, adrenaline + 0.7f);
        }
        lastHurtTime = player.hurtTime;
        lastHealth = health;
        adrenaline *= 0.9975f; // ~14 s half-life
        if (adrenaline < 0.01f) adrenaline = 0f;

        // --- environment ---
        if (++scanTimer >= 20) {
            scanTimer = 0;
            nearbyHeat = scanHeatSources(level, player.blockPosition());
            sheltered = computeSheltered(level, player);
        }
        ambient = computeAmbient(level, player);

        float target = NORMAL + (ambient - 22f) * 0.07f;

        // clothing insulates against cold a bit
        if (target < NORMAL) {
            target = NORMAL - (NORMAL - target) * (1f - insulation(player));
        }
        target = Math.max(33.0f, Math.min(39.8f, target));

        if (player.isSprinting()) target += 0.4f;
        target += adrenaline;
        if (player.getTicksFrozen() > 0) target = Math.min(target, 34.5f);
        target = Math.max(33.0f, Math.min(40.5f, target));

        float rate = 0.004f;
        if (player.isInWater()) rate = 0.008f;
        if (player.isOnFire() || player.isInLava()) rate = 0.015f;
        if (player.getTicksFrozen() > 0) rate = 0.012f;
        if (hurt) rate = 0.05f; // adrenaline kicks in fast
        body += (target - body) * rate;
    }

    private static float computeAmbient(Level level, Player player) {
        BlockPos pos = player.blockPosition();

        if (player.isInLava()) return 70f;
        if (player.isOnFire()) return 55f;

        float t;
        if (level.dimension() == Level.NETHER) {
            t = 42f;
        } else if (level.dimension() == Level.END) {
            t = 8f;
        } else {
            float biomeTemp = level.getBiome(pos).value().getBaseTemperature();
            t = biomeTemp * 25f; // plains 0.8 -> 20C, desert 2.0 -> 50C, snowy 0.0 -> 0C
            t = Math.min(t, 42f);
            // altitude: colder high up
            if (pos.getY() > 90) t -= (pos.getY() - 90) * 0.12f;
            // underground is a stable ~14C
            if (pos.getY() < 50 && !level.canSeeSky(pos)) {
                t = t + (14f - t) * 0.7f;
            }
            boolean exposed = level.canSeeSky(pos.above());
            if (exposed) {
                long time = level.getOverworldClockTime() % 24000L;
                boolean night = time > 13000L && time < 23000L;
                if (night) t -= 7f;
                if (level.isRainingAt(pos.above())) t -= 5f;
                else if (level.isRaining()) t -= 2f;
            }
        }

        if (sheltered) {
            // a house keeps a comfortable room temperature
            t = t + (21f - t) * 0.65f;
        }

        // nearby fire / lava / campfires / lit furnaces
        t += nearbyHeat;

        // a strong block light (torches, lanterns, fire) inside means it's warm-ish
        int blockLight = level.getBrightness(LightLayer.BLOCK, pos);
        if (sheltered && blockLight >= 10) t += (blockLight - 9) * 0.6f;

        if (player.isInWater()) t = Math.min(t, 12f) - 4f;
        if (player.getTicksFrozen() > 0) t = Math.min(t, -15f);

        return t;
    }

    /** Roof over head and some walls around. */
    private static boolean computeSheltered(Level level, Player player) {
        BlockPos head = player.blockPosition().above();
        if (level.canSeeSky(head)) return false;
        // look for a roof within 6 blocks
        boolean roof = false;
        for (int dy = 1; dy <= 6 && !roof; dy++) {
            if (!level.getBlockState(head.above(dy)).isAir()) roof = true;
        }
        if (!roof) return false;
        // count walls in the 4 horizontal directions within 6 blocks
        int walls = 0;
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            for (int i = 1; i <= 6; i++) {
                BlockPos p = head.offset(d[0] * i, 0, d[1] * i);
                if (!level.getBlockState(p).isAir()) {
                    walls++;
                    break;
                }
            }
        }
        return walls >= 3;
    }

    private static float scanHeatSources(Level level, BlockPos center) {
        float heat = 0f;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    p.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    float h = heatOf(level.getBlockState(p));
                    if (h <= 0f) continue;
                    float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                    heat += h / (1f + dist * dist * 0.5f);
                }
            }
        }
        return Math.min(heat, 30f);
    }

    private static float heatOf(BlockState s) {
        if (s.is(Blocks.LAVA)) return 14f;
        if (s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)) return 10f;
        if (s.is(Blocks.MAGMA_BLOCK)) return 5f;
        if (s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)
                || s.is(Blocks.FURNACE) || s.is(Blocks.BLAST_FURNACE) || s.is(Blocks.SMOKER)) {
            if (s.hasProperty(BlockStateProperties.LIT) && s.getValue(BlockStateProperties.LIT)) return 9f;
            return 0f;
        }
        if (s.is(Blocks.TORCH) || s.is(Blocks.WALL_TORCH) || s.is(Blocks.LANTERN)) return 0.8f;
        return 0f;
    }

    private static float insulation(Player player) {
        float ins = 0f;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot slot : slots) {
            ItemStack st = player.getItemBySlot(slot);
            if (st.isEmpty()) continue;
            String id = st.getItem().getDescriptionId();
            ins += id.contains("leather") ? 0.12f : 0.06f;
        }
        return Math.min(0.45f, ins);
    }
}
