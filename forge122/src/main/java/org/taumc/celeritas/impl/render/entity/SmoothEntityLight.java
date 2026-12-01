package org.taumc.celeritas.impl.render.entity;

import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;

public final class SmoothEntityLight {
    private static final Int2LongOpenHashMap MULTIPASS_SAMPLES = new Int2LongOpenHashMap();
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
        var world = entity.world;
        float delta = entity.ticksExisted == 0 ? 1.0F : partialTicks;
        float eyeHeight = entity.getEyeHeight();
        double x = entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * delta - 0.5;
        double y = entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * delta + eyeHeight - 0.5;
        double z = entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * delta - 0.5;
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

            int packed = eyeLight >= 0 && sx == eyeX && sy == eyeY && sz == eyeZ
                    ? eyeLight : world.getCombinedLight(this.pos, 0);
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
