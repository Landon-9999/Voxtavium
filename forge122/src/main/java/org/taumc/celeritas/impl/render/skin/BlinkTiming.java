package org.taumc.celeritas.impl.render.skin;

import it.unimi.dsi.fastutil.HashCommon;

import java.util.UUID;

public record BlinkTiming(int frequency, int length) {
    public static final BlinkTiming DEFAULT = new BlinkTiming(150, 5);

    public BlinkTiming {
        if (frequency < 1 || length < 1) throw new IllegalArgumentException("Blink timing must be positive");
        length = Math.min(length, frequency);
    }

    public static int seed(UUID id) {
        return HashCommon.mix(id.hashCode());
    }

    public int frame(int seed, int age, boolean sleeping, boolean blind, boolean hasHalf) {
        if (sleeping) return 1;
        if (blind) return hasHalf ? 2 : 1;
        long time = Integer.toUnsignedLong(age) + Integer.toUnsignedLong(seed);
        int cycle = (int) (time / frequency);
        int offset = Math.floorMod(HashCommon.mix(seed + cycle), frequency - length + 1);
        int tick = (int) (time % frequency) - offset;
        if (tick < 0 || tick >= length) return 0;
        int transition = length / 3;
        return hasHalf && (tick < transition || tick >= length - transition) ? 2 : 1;
    }
}
