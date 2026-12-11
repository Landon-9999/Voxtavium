package org.taumc.celeritas.impl.shaders;

public final class FbpParticleBatches {
    private static Runnable flush;

    private FbpParticleBatches() {
    }

    public static void register(Runnable flushBatches) {
        flush = flushBatches;
    }

    public static void flushIfPresent() {
        if (flush != null) flush.run();
    }
}
