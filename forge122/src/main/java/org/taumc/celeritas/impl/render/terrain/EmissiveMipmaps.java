package org.taumc.celeritas.impl.render.terrain;

import org.embeddedt.embeddium.impl.util.color.ColorSRGB;

public final class EmissiveMipmaps {
    private EmissiveMipmaps() {
    }

    public static void generate(int[][] frame, int width, int levels, boolean alphaOnly) {
        for (int level = 1; level <= levels; level++) {
            int stride = width >> (level - 1);
            int[] source = frame[level - 1];
            int height = source.length / stride;
            if (stride < 2 || height < 2) break;
            if (frame[level] != null) continue;
            int[] pixels = new int[(stride >> 1) * (height >> 1)];
            frame[level] = pixels;
            int index = 0;
            for (int y = 0; y + 1 < height; y += 2) {
                for (int x = 0; x + 1 < stride; x += 2) {
                    int i = y * stride + x;
                    int a = source[i], b = source[i + 1], c = source[i + stride], d = source[i + stride + 1];
                    int weight = (a >>> 24) + (b >>> 24) + (c >>> 24) + (d >>> 24);
                    int alpha = (weight + 2) >> 2;
                    pixels[index++] = alphaOnly || alpha == 0 ? alpha << 24 : ColorSRGB.linearToSrgb(
                            channel(a, b, c, d, 16) / weight,
                            channel(a, b, c, d, 8) / weight,
                            channel(a, b, c, d, 0) / weight, alpha);
                }
            }
        }
    }

    private static float channel(int a, int b, int c, int d, int shift) {
        return ColorSRGB.srgbToLinear(a >> shift & 255) * (a >>> 24)
                + ColorSRGB.srgbToLinear(b >> shift & 255) * (b >>> 24)
                + ColorSRGB.srgbToLinear(c >> shift & 255) * (c >>> 24)
                + ColorSRGB.srgbToLinear(d >> shift & 255) * (d >>> 24);
    }
}
