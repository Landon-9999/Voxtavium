package org.taumc.celeritas.impl.world.biome;

import java.util.Arrays;
import net.minecraft.world.biome.Biome;

public final class BiomeIdCache {
    private static final Biome[] BIOMES = new Biome[256];

    private BiomeIdCache() {
    }

    public static Biome get(int id) {
        return id >= 0 && id < BIOMES.length ? BIOMES[id] : null;
    }

    public static void put(int id, Biome biome) {
        if (biome != null && id >= 0 && id < BIOMES.length) {
            BIOMES[id] = biome;
        }
    }

    public static void clear() {
        Arrays.fill(BIOMES, null);
    }
}
