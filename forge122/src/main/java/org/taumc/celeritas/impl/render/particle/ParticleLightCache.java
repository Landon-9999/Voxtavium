/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.render.particle;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import org.taumc.celeritas.impl.render.light.DynamicLighting;

public final class ParticleLightCache {
    private static final int MISSING = Integer.MIN_VALUE;
    private static final Long2IntOpenHashMap CACHE = new Long2IntOpenHashMap(256);
    private static World cachedWorld;
    private static boolean active;
    private static Thread renderThread;
    private static int dynamicLight;

    static {
        CACHE.defaultReturnValue(MISSING);
    }

    private ParticleLightCache() {
    }

    public static void begin(boolean enabled) {
        active = enabled;

        if (enabled) {
            CACHE.clear();
            cachedWorld = null;
        }
    }

    public static void end() {
        active = false;
        cachedWorld = null;
    }

    public static int beginParticle(int light) {
        renderThread = Thread.currentThread();
        int previous = dynamicLight;
        dynamicLight = light & 0xFFFF;
        return previous;
    }

    public static void endParticle(int previous) {
        dynamicLight = previous;
    }

    public static int getDynamicLight() {
        return dynamicLight != 0 && Thread.currentThread() == renderThread ? dynamicLight : 0;
    }

    public static int getBrightness(World world, double posX, double posY, double posZ) {
        int x = MathHelper.floor(posX);
        int y = MathHelper.floor(posY);
        int z = MathHelper.floor(posZ);

        if (!active) {
            return sample(world, x, y, z);
        }

        if (cachedWorld != world) {
            CACHE.clear();
            cachedWorld = world;
        }

        long key = ((long) x & 67108863L) << 38
                | ((long) y & 4095L) << 26
                | (long) z & 67108863L;
        int brightness = CACHE.get(key);

        if (brightness == MISSING) {
            brightness = sample(world, x, y, z);
            CACHE.put(key, brightness);
        }

        return brightness;
    }

    private static int sample(World world, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!world.isBlockLoaded(pos)) {
            return 0;
        }
        int token = DynamicLighting.beginStaticLightQueries();
        try {
            return world.getCombinedLight(pos, 0);
        } finally {
            DynamicLighting.endStaticLightQueries(token);
        }
    }
}
