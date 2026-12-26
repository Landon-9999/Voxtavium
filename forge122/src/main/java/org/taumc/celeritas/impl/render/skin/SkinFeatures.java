package org.taumc.celeritas.impl.render.skin;

import java.awt.image.BufferedImage;
import java.util.Arrays;

public record SkinFeatures(Frame open, Frame closed, Frame half) {
    public record Frame(int[] pixels, int[] emissive, int[] glint, Frame slim) {}

    private static final int SIZE = 64;
    private static final int MIN_OPACITY = 255 * 40 / 100;
    private static final int EMISSIVE = 0xffff00ff;
    private static final int GLINT = 0xff00ffff;
    private static final int[] CHOICES = {
            EMISSIVE, GLINT, 0xffff0000, 0xff00ff00, 0xff7f4000, 0xff0000ff, 0xffff7f00, 0xffffff22
    };
    private static final int[] MARKER = {
            0xff7f0000, 0xffff0000, 0xff00ff00, 0xff007f00,
            0xffff0000, 0,          0,          0xff00ff00,
            0xff0000ff, 0,          0,          0xffffffff,
            0xff00007f, 0xff0000ff, 0xffffffff, 0xff7f7f7f
    };

    private record Opacity(boolean classic, boolean slim) {}

    private record Region(int base, int overlay, int width, int height, int slimWidth) {
        Region(int base, int overlay, int width, int height) {
            this(base, overlay, width, height, width);
        }
    }

    private static final Region[] SKIN = {
            new Region(at(8, 0), at(40, 0), 16, 8),
            new Region(at(0, 8), at(32, 8), 32, 8),
            new Region(at(4, 16), at(4, 32), 8, 4),
            new Region(at(20, 16), at(20, 32), 16, 4),
            new Region(at(44, 16), at(44, 32), 8, 4, 6),
            new Region(at(0, 20), at(0, 36), 56, 12, 54),
            new Region(at(20, 48), at(4, 48), 8, 4),
            new Region(at(36, 48), at(52, 48), 8, 4, 6),
            new Region(at(16, 52), at(0, 52), 16, 12),
            new Region(at(32, 52), at(48, 52), 16, 12, 14)
    };

    public static boolean marked(BufferedImage raw) {
        if (raw == null || raw.getWidth() != SIZE || raw.getHeight() != SIZE) return false;
        for (int i = 0; i < MARKER.length; i++) {
            if (MARKER[i] != 0 && raw.getRGB(i % 4, 16 + i / 4) != MARKER[i]) return false;
        }
        return true;
    }

    public static SkinFeatures decode(BufferedImage raw) {
        if (!marked(raw)) return null;
        int[] pixels = raw.getRGB(0, 0, SIZE, SIZE, null, 0, SIZE);
        int[] emissive = palette(pixels, EMISSIVE);
        int[] glint = palette(pixels, GLINT);
        int[] closed = null;
        int[] half = null;
        int mode = choice(pixels[at(52, 16)]);
        if (mode == 1 || mode == 2) {
            closed = face(pixels, 0);
            if (mode == 2) half = face(pixels, 24);
        } else if (mode >= 3 && mode <= 5) {
            int height = 1 << (mode - 3);
            int row = choice(pixels[at(52, 19)]) - 1;
            if (row >= 0 && row + height <= 8) {
                int target = at(8, 8 + row);
                closed = pixels.clone();
                copyRows(pixels, at(12, 16), closed, target, height);
                if (height > 1) {
                    half = pixels.clone();
                    copyRows(pixels, height == 2 ? at(12, 18) : at(36, 16), half, target, height);
                }
            }
        }

        boolean forceOpaque = pixels[at(53, 18)] == EMISSIVE;
        Opacity base = opacity(pixels, new Opacity(forceOpaque, forceOpaque));
        return new SkinFeatures(frame(pixels, emissive, glint, base),
                closed == null ? null : frame(closed, emissive, glint, opacity(closed, base)),
                half == null ? null : frame(half, emissive, glint, opacity(half, base)));
    }

    private static int at(int x, int y) {
        return y * SIZE + x;
    }

    private static int choice(int color) {
        for (int i = 0; i < CHOICES.length; i++) {
            if (color == CHOICES[i]) return i + 1;
        }
        return 0;
    }

    private static int[] face(int[] pixels, int x) {
        int[] blink = pixels.clone();
        copyRows(pixels, at(x, 0), blink, at(8, 8), 8);
        copyRows(pixels, at(x + 32, 0), blink, at(40, 8), 8);
        return blink;
    }

    private static void copyRows(int[] source, int from, int[] target, int to, int height) {
        for (int y = 0; y < height; y++) {
            System.arraycopy(source, from + y * SIZE, target, to + y * SIZE, 8);
        }
    }

    private static int[] palette(int[] pixels, int selector) {
        int box = -1;
        for (int i = 0; i < 4; i++) {
            if (pixels[at(1 + i / 2, 17 + i % 2)] != selector) continue;
            if (box != -1) return null;
            box = i;
        }
        if (box == -1) return null;

        int[] colors = new int[64];
        for (int y = 0; y < 8; y++) {
            System.arraycopy(pixels, at(56, 16 + box * 8 + y), colors, y * 8, 8);
        }
        Arrays.sort(colors);
        return colors;
    }

    private static int[] mask(int[] pixels, int[] palette) {
        if (palette == null) return null;
        int[] mask = null;
        for (Region region : SKIN) {
            for (int layer = 0; layer < 2; layer++) {
                int start = layer == 0 ? region.base : region.overlay;
                for (int y = 0; y < region.height; y++, start += SIZE) {
                    for (int i = start; i < start + region.width; i++) {
                        int pixel = pixels[i];
                        if ((pixel >>> 24) == 0 || Arrays.binarySearch(palette, pixel) < 0) continue;
                        if (mask == null) mask = new int[pixels.length];
                        mask[i] = pixel;
                    }
                }
            }
        }
        return mask;
    }

    private static Opacity opacity(int[] pixels, Opacity forced) {
        if (forced.classic && forced.slim) return forced;
        int shared = 0;
        int classicOnly = 0;
        for (Region region : SKIN) {
            for (int y = 0, start = region.base; y < region.height; y++, start += SIZE) {
                int i = start;
                for (; i < start + region.slimWidth; i++) shared += (pixels[i] >>> 24) - MIN_OPACITY;
                for (; i < start + region.width; i++) classicOnly += (pixels[i] >>> 24) - MIN_OPACITY;
            }
        }
        return new Opacity(forced.classic || shared + classicOnly < 0, forced.slim || shared < 0);
    }

    private static Frame frame(int[] pixels, int[] emissive, int[] glint, Opacity opacity) {
        int[] emission = mask(pixels, emissive);
        int[] shine = mask(pixels, glint);
        if (!opacity.classic && !opacity.slim) return new Frame(pixels, emission, shine, null);

        boolean different = opacity.classic != opacity.slim;
        int[] opaque = different ? pixels.clone() : pixels;
        for (Region region : SKIN) {
            for (int y = 0, start = region.base; y < region.height; y++, start += SIZE) {
                for (int i = start; i < start + region.width; i++) opaque[i] |= 0xff000000;
            }
        }
        Frame slim = different ? new Frame(opacity.slim ? opaque : pixels, emission, shine, null) : null;
        return new Frame(opacity.classic ? opaque : pixels, emission, shine, slim);
    }
}
