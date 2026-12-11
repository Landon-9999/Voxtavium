package org.taumc.celeritas.impl.render.entity;

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import org.taumc.celeritas.impl.render.light.DynamicLighting;

import java.util.Arrays;

public final class SmoothEntityLight {
    private static final Int2LongOpenHashMap MULTIPASS_SAMPLES = new Int2LongOpenHashMap();
    private static final int CACHE_SIZE = 512;
    private static final long[] positions = new long[CACHE_SIZE];
    private static final int[] lights = new int[CACHE_SIZE];
    private static World passWorld;
    private static boolean populated;
    private static Entity capturedEntity;
    private static int capturedEyeLight = -1;
    private static Entity lastSampleEntity;
    private static float lastSamplePartialTicks;
    private static float lastSampleBlock;
    private static float lastSampleSky;
    private static float multipassPartialTicks = Float.NaN;

    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private float blockLight;
    private float skyLight;

    public static Entity capturedEntity() {
        return capturedEntity;
    }

    public static int capturedEyeLight() {
        return capturedEyeLight;
    }

    public static void setBrightnessCapture(Entity entity, int eyeLight) {
        capturedEntity = entity;
        capturedEyeLight = eyeLight;
    }

    public static void recordEyeLight(Entity entity, int eyeLight) {
        if (capturedEntity == entity) capturedEyeLight = eyeLight;
    }

    public static void beginFrame() {
        MULTIPASS_SAMPLES.clear();
        lastSampleEntity = null;
    }

    public static void beginWorldPass(World world) {
        if (populated) {
            Arrays.fill(lights, 0);
            populated = false;
        }
        passWorld = world;
    }

    public static void endWorldPass() {
        passWorld = null;
    }

    private static int worldLight(World world, BlockPos pos) {
        long key = pos.toLong();
        int slot = (int) HashCommon.mix(key) & (CACHE_SIZE - 1);
        int encoded = lights[slot];
        if (encoded != 0 && positions[slot] == key) return encoded - 1;
        int light = world.getCombinedLight(pos, 0);
        positions[slot] = key;
        lights[slot] = light + 1;
        populated = true;
        return light;
    }

    public static void rememberForMultipass(Entity entity, float partialTicks) {
        if (lastSampleEntity != entity || lastSamplePartialTicks != partialTicks) return;
        if (multipassPartialTicks != partialTicks) {
            MULTIPASS_SAMPLES.clear();
            multipassPartialTicks = partialTicks;
        }
        long packed = (long) Float.floatToRawIntBits(lastSampleBlock) << 32 | (Float.floatToRawIntBits(lastSampleSky) & 0xFFFFFFFFL);
        MULTIPASS_SAMPLES.put(entity.getEntityId(), packed);
    }

    public boolean sampleHand(Entity player, float partialTicks) {
        return this.sample(player, partialTicks, -1);
    }

    public boolean sampleEntity(Entity entity, float partialTicks, float originalBlock, float originalSky, boolean multipass) {
        if (!multipass) lastSampleEntity = null;
        int eyeLight = capturedEntity == entity ? capturedEyeLight : -1;
        if (eyeLight < 0) return false;

        boolean smoothBlock = originalBlock == (eyeLight & 0xFFFF);
        boolean smoothSky = originalSky == (eyeLight >>> 16);
        if (!smoothBlock && !smoothSky) return false;

        long sampled = multipass && multipassPartialTicks == partialTicks
                ? MULTIPASS_SAMPLES.getOrDefault(entity.getEntityId(), -1L) : -1L;
        if (sampled != -1L) {
            this.blockLight = Float.intBitsToFloat((int) (sampled >>> 32));
            this.skyLight = Float.intBitsToFloat((int) sampled);
        } else if (!this.sample(entity, partialTicks, eyeLight)) {
            return false;
        }
        if (!multipass) {
            lastSampleEntity = entity;
            lastSamplePartialTicks = partialTicks;
            lastSampleBlock = this.blockLight;
            lastSampleSky = this.skyLight;
        }
        if (!smoothBlock) this.blockLight = originalBlock;
        if (!smoothSky) this.skyLight = originalSky;
        return true;
    }

    private boolean sample(Entity entity, float partialTicks, int eyeLight) {
        float delta = entity.ticksExisted == 0 ? 1.0F : partialTicks;
        float eyeHeight = entity.getEyeHeight();
        double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * delta - 0.5;
        double y = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * delta + eyeHeight - 0.5;
        double z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * delta - 0.5;
        return this.sampleAt(entity, x, y, z, eyeLight, eyeHeight);
    }

    public boolean samplePickup(Entity item, double x, double y, double z) {
        float eyeHeight = item.getEyeHeight();
        return this.sampleAt(item, x - 0.5, y + eyeHeight - 0.5, z - 0.5, -1, eyeHeight);
    }

    private boolean sampleAt(Entity entity, double x, double y, double z, int eyeLight, float eyeHeight) {
        var world = entity.world;
        boolean cache = eyeLight >= 0 && world == passWorld && !DynamicLighting.hasActiveReceiverQueries();
        int minX = MathHelper.floor(x);
        int minY = MathHelper.floor(y);
        int minZ = MathHelper.floor(z);
        float fracX = (float) (x - minX);
        float fracY = (float) (y - minY);
        float fracZ = (float) (z - minZ);
        int eyeX = eyeLight >= 0 ? MathHelper.floor(entity.posX) : 0;
        int eyeY = eyeLight >= 0 ? MathHelper.floor(entity.posY + eyeHeight) : 0;
        int eyeZ = eyeLight >= 0 ? MathHelper.floor(entity.posZ) : 0;
        float blockSum = 0.0F;
        float skySum = 0.0F;
        float totalWeight = 0.0F;
        for (int i = 0; i < 8; i++) {
            int dx = i & 1;
            int dy = (i >> 1) & 1;
            int dz = i >> 2;
            float weight = (dx == 0 ? 1.0F - fracX : fracX)
                    * (dy == 0 ? 1.0F - fracY : fracY)
                    * (dz == 0 ? 1.0F - fracZ : fracZ);
            if (weight == 0.0F) continue;

            int sx = minX + dx;
            int sy = minY + dy;
            int sz = minZ + dz;
            this.pos.setPos(sx, sy, sz);
            if (!world.isBlockLoaded(this.pos, false)) continue;

            int packed;
            if (eyeLight >= 0 && sx == eyeX && sy == eyeY && sz == eyeZ) {
                packed = eyeLight;
            } else {
                packed = cache ? worldLight(world, this.pos) : world.getCombinedLight(this.pos, 0);
            }
            blockSum += (packed & 0xFFFF) * weight;
            skySum += (packed >>> 16) * weight;
            totalWeight += weight;
        }
        if (totalWeight == 0.0F) return false;

        this.blockLight = blockSum / totalWeight;
        this.skyLight = skySum / totalWeight;
        return true;
    }

    public float blockLight() {
        return this.blockLight;
    }

    public float skyLight() {
        return this.skyLight;
    }
}
