package org.taumc.celeritas.impl.compat.biomesoplenty;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import org.taumc.celeritas.CeleritasVintage;

import java.lang.ref.WeakReference;
import java.util.Arrays;

public final class BiomesOPlentyFogBiomeCache {
    private static final int CACHE_AXIS_BITS = 7;
    private static final int CACHE_AXIS_MASK = (1 << CACHE_AXIS_BITS) - 1;
    private static final long[] KEYS = new long[1 << (CACHE_AXIS_BITS * 2)];
    private static final Biome[] BIOMES = new Biome[KEYS.length];
    private static WeakReference<World> worldReference = new WeakReference<>(null);

    private BiomesOPlentyFogBiomeCache() {
    }

    public static Biome getBiome(World world, BlockPos pos) {
        if (!CeleritasVintage.options().advanced.useBiomesOPlentyFogBiomeCache) {
            if (worldReference.get() != null) {
                clear();
            }
            return world.getBiome(pos);
        }

        if (worldReference.get() != world) {
            Arrays.fill(BIOMES, null);
            worldReference = new WeakReference<>(world);
        }

        int x = pos.getX();
        int z = pos.getZ();
        int index = (x & CACHE_AXIS_MASK) << CACHE_AXIS_BITS | z & CACHE_AXIS_MASK;
        long key = (long) x << 32 | z & 0xFFFFFFFFL;
        Biome biome = BIOMES[index];
        if (biome != null && KEYS[index] == key) {
            return biome;
        }

        biome = world.getBiome(pos);
        KEYS[index] = key;
        BIOMES[index] = biome;
        return biome;
    }

    private static void clear() {
        Arrays.fill(BIOMES, null);
        worldReference.clear();
    }
}
