package org.taumc.celeritas.impl.shaders;

public final class EmissiveTextureMask {
    private EmissiveTextureMask() {
    }

    public static void convertToLabPbr(int[] argbPixels) {
        for (int i = 0; i < argbPixels.length; i++) {
            int alpha = argbPixels[i] >>> 24;
            int emission = (alpha * 254 + 127) / 255;
            argbPixels[i] = emission << 24;
        }
    }
}
