package org.taumc.celeritas.impl.render.terrain;

import org.embeddedt.embeddium.impl.render.chunk.sprite.SpriteTransparencyLevel;
import org.embeddedt.embeddium.impl.util.color.ColorSRGB;

import java.util.Arrays;
import java.util.List;

public final class SpriteMipmaps {
    private static final int CUTOFF = 128;
    private enum Filter { CUTOUT, EMISSIVE, LAB_PBR_EMISSION }

    private SpriteMipmaps() {
    }

    public static SpriteTransparencyLevel prepare(List<int[][]> frames, int width, int levels, boolean terrain, boolean emissive) {
        boolean transparent = false;
        boolean translucent = false;
        for (int[][] frame : frames) {
            if (frame == null || frame[0] == null) continue;
            if (emissive && levels > 0) generate(frame, width, levels, Filter.EMISSIVE);
            if (translucent) continue;
            for (int color : frame[0]) {
                int alpha = color >>> 24;
                if (alpha == 0) {
                    transparent = true;
                } else if (alpha != 255) {
                    translucent = true;
                    break;
                }
            }
        }

        var result = SpriteTransparencyLevel.of(transparent, translucent);
        if (terrain && !emissive && levels > 0 && result == SpriteTransparencyLevel.TRANSPARENT) {
            int[] histogram = null;
            for (int[][] frame : frames) {
                if (frame == null || frame[0] == null) continue;
                int covered = fillTransparentColors(frame[0]);
                if (covered == 0 || covered == frame[0].length) continue;
                int generated = generate(frame, width, levels, Filter.CUTOUT);
                while (generated != 0) {
                    int level = Integer.numberOfTrailingZeros(generated);
                    generated &= generated - 1;
                    int[] pixels = frame[level];
                    int total = frame[0].length;
                    long scaled = (long) covered * pixels.length;
                    int target = (int) ((scaled + total / 2) / total);
                    boolean halfTexel = ((long) target * total - scaled) * 2 == total;
                    if (histogram == null) histogram = new int[256];
                    else Arrays.fill(histogram, 0);
                    preserveCoverage(pixels, width >> level, target, halfTexel, histogram);
                }
            }
        }
        return result;
    }

    private static int fillTransparentColors(int[] pixels) {
        float r = 0, g = 0, b = 0;
        int covered = 0;
        for (int color : pixels) {
            if ((color >>> 24) == 0) continue;
            r += ColorSRGB.srgbToLinear(color >>> 16);
            g += ColorSRGB.srgbToLinear(color >>> 8);
            b += ColorSRGB.srgbToLinear(color);
            covered++;
        }
        if (covered != 0 && covered != pixels.length) {
            int average = ColorSRGB.linearToSrgb(r / covered, g / covered, b / covered, 0);
            for (int i = 0; i < pixels.length; i++) {
                if ((pixels[i] >>> 24) == 0) pixels[i] = average;
            }
        }
        return covered;
    }

    public static void generateLabPbrEmission(int[][] frame, int width, int levels) {
        generate(frame, width, levels, Filter.LAB_PBR_EMISSION);
    }

    private static int generate(int[][] frame, int width, int levels, Filter filter) {
        int generated = 0;
        for (int level = 1; level <= levels && level < frame.length; level++) {
            int stride = width >> (level - 1);
            if (stride < 2) break;
            int[] source = frame[level - 1];
            int height = source.length / stride;
            if (height < 2) break;
            if (frame[level] != null) continue;
            int[] pixels = new int[(stride >> 1) * (height >> 1)];
            frame[level] = pixels;
            generated |= 1 << level;
            int index = 0;
            for (int y = 0; y + 1 < height; y += 2) {
                for (int x = 0; x + 1 < stride; x += 2) {
                    int i = y * stride + x;
                    int a = source[i], b = source[i + 1], c = source[i + stride], d = source[i + stride + 1];
                    if (filter == Filter.LAB_PBR_EMISSION) {
                        pixels[index++] = averageAlpha(a, b, c, d) << 24;
                    } else {
                        int bias = filter == Filter.CUTOUT ? 1 + (a >>> 31) : 2;
                        int color = blend(a, b, c, d, bias);
                        pixels[index++] = filter == Filter.EMISSIVE && (color >>> 24) == 0 ? 0 : color;
                    }
                }
            }
        }
        return generated;
    }

    private static void preserveCoverage(int[] pixels, int width, int target, boolean halfTexel, int[] histogram) {
        int visible = 0;
        for (int pixel : pixels) {
            int alpha = pixel >>> 24;
            histogram[alpha]++;
            if (alpha >= CUTOFF) visible++;
        }
        if (visible == target) return;

        boolean promote = visible < target;
        int direction = promote ? -1 : 1;
        int boundary = promote ? CUTOFF - 1 : CUTOFF;
        int remaining = Math.abs(target - visible);
        while (boundary > 0 && boundary < 255 && remaining > histogram[boundary]) {
            remaining -= histogram[boundary];
            boundary += direction;
        }

        int ties = histogram[boundary];
        int step = !promote && halfTexel ? Math.min(remaining + 1, ties) : remaining;
        int error = ties / 2;
        int corrected = (promote ? CUTOFF : CUTOFF - 1) << 24;
        for (int row = 0; row < pixels.length; row += width) {
            boolean reverse = (row / width & 1) != 0;
            for (int x = 0; x < width; x++) {
                int i = row + (reverse ? width - 1 - x : x);
                int alpha = pixels[i] >>> 24;
                if (alpha == 0 || alpha == 255) continue;
                if (promote ? alpha < boundary || alpha >= CUTOFF : alpha > boundary || alpha < CUTOFF) continue;
                if (alpha == boundary) {
                    if (remaining == 0) continue;
                    error += step;
                    if (error < ties) continue;
                    error -= ties;
                    remaining--;
                }
                pixels[i] = pixels[i] & 0xFFFFFF | corrected;
            }
        }
    }

    private static int averageAlpha(int a, int b, int c, int d) {
        return ((a >>> 24) + (b >>> 24) + (c >>> 24) + (d >>> 24) + 2) >> 2;
    }

    public static int blend(int a, int b, int c, int d) {
        return blend(a, b, c, d, 2);
    }

    private static int blend(int a, int b, int c, int d, int alphaBias) {
        if (a == b && a == c && a == d) return a;
        int weight = (a >>> 24) + (b >>> 24) + (c >>> 24) + (d >>> 24);
        if (weight == 0) return 0;
        return ColorSRGB.linearToSrgb(
                channel(a, b, c, d, 16) / weight,
                channel(a, b, c, d, 8) / weight,
                channel(a, b, c, d, 0) / weight, (weight + alphaBias) >> 2);
    }

    private static float channel(int a, int b, int c, int d, int shift) {
        return ColorSRGB.srgbToLinear(a >> shift & 255) * (a >>> 24)
                + ColorSRGB.srgbToLinear(b >> shift & 255) * (b >>> 24)
                + ColorSRGB.srgbToLinear(c >> shift & 255) * (c >>> 24)
                + ColorSRGB.srgbToLinear(d >> shift & 255) * (d >>> 24);
    }
}
