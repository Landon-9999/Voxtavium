package org.taumc.celeritas.impl.render.terrain;

import org.embeddedt.embeddium.impl.render.chunk.sprite.SpriteTransparencyLevel;

import java.util.Arrays;
import java.util.List;

public final class SpriteMipmapsTest {
    public static void main(String[] args) {
        checkBlend();
        checkCutoutAnimation();
        checkComplementaryMasks();
        checkAuthoredLevels();
        checkNonCutouts();
        checkEmission();
    }

    private static void checkBlend() {
        int red = 0xFFFF0000, blue = 0xFF0000FF, clear = 0x0000FF00;
        if (SpriteMipmaps.blend(red, clear, clear, clear) != 0x40FF0000) {
            throw new AssertionError("An isolated opaque pixel must retain its hue and one quarter of its opacity");
        }
        int edge = SpriteMipmaps.blend(red, blue, clear, clear);
        if (edge != 0x80BC00BC || edge != SpriteMipmaps.blend(red, clear, clear, blue)) {
            throw new AssertionError("Half-covered edges must blend in linear light regardless of orientation");
        }
        int translucent = SpriteMipmaps.blend(red, 0x550000FF, clear, clear);
        if (translucent != 0x55E10089) {
            throw new AssertionError("Translucent texels must contribute in proportion to their alpha");
        }
    }

    private static int[][] foliage(int opaquePerQuad) {
        int[][] frame = new int[4][];
        frame[0] = new int[64];
        for (int i = 0; i < frame[0].length; i++) {
            if ((i & 1) + (i / 8 % 2) * 2 < opaquePerQuad) frame[0][i] = 0xFF00FF00;
        }
        return frame;
    }

    private static void checkCutoutAnimation() {
        int[][] sparse = foliage(1), half = foliage(2), dense = foliage(3);
        var level = SpriteMipmaps.prepare(Arrays.asList(sparse, null, half, dense), 8, 3, true, false);
        if (level != SpriteTransparencyLevel.TRANSPARENT) throw new AssertionError("Generated mips must not change the render layer");
        for (int[][] frame : List.of(sparse, half, dense)) {
            int covered = frame == sparse ? 1 : frame == half ? 2 : 3;
            for (int mip = 1; mip <= 3; mip++) {
                int visible = 0;
                for (int pixel : frame[mip]) {
                    if ((pixel >>> 24) >= 128) visible++;
                    if ((pixel & 0xFFFFFF) != 0x00FF00) throw new AssertionError("Coverage adjustment altered leaf color");
                }
                if (visible != (frame[mip].length * covered + 2) / 4) {
                    throw new AssertionError("Lost coverage for " + covered + " opaque texels per quad at mip " + mip);
                }
            }
        }
        if (sparse[3][0] >>> 24 != 64 || dense[3][0] >>> 24 != 191) {
            throw new AssertionError("A corrected mip must not bias the next level's filter");
        }
    }

    private static void checkComplementaryMasks() {
        for (int covered = 1; covered < 64; covered++) {
            int[][] side = new int[4][], overlay = new int[4][];
            side[0] = new int[64];
            overlay[0] = new int[64];
            for (int i = 0; i < 64; i++) {
                int index = i * 29 % 64;
                if (i < covered) side[0][index] = 0xFF805020;
                else overlay[0][index] = 0xFF80C050;
            }
            SpriteMipmaps.prepare(List.<int[][]>of(side), 8, 3, true, false);
            SpriteMipmaps.prepare(List.<int[][]>of(overlay), 8, 3, true, false);
            for (int mip = 1; mip <= 3; mip++) {
                int size = side[mip].length;
                int baseCount = 0, overlayCount = 0;
                for (int i = 0; i < size; i++) {
                    int a = side[mip][i] >>> 24, b = overlay[mip][i] >>> 24;
                    if (a + b < 255) throw new AssertionError("Gap between complementary masks at mip " + mip);
                    if (a >= 128) baseCount++;
                    if (b >= 128) overlayCount++;
                }
                if (baseCount != (covered * size + 32) / 64 || overlayCount != ((64 - covered) * size + 32) / 64) {
                    throw new AssertionError("Changed cutout coverage at mip " + mip + " for " + covered + " texels");
                }
            }
        }
    }

    private static void checkAuthoredLevels() {
        int[] authored = {0xFFFFFFFF, 0, 0, 0, 0, 0, 0, 0};
        int[][] frame = {Arrays.copyOf(foliage(3)[0], 32), authored, null};
        SpriteMipmaps.prepare(List.<int[][]>of(frame), 8, 2, true, false);
        if (frame[1] != authored || authored[0] != -1 || authored[1] != 0 || frame[2][0] != 0x80FFFFFF || frame[2][1] != 0) {
            throw new AssertionError("Keep authored rectangular mips and build missing levels without filling empty regions");
        }
    }

    private static void checkNonCutouts() {
        int[][] binary = foliage(1), translucent = foliage(1);
        translucent[0][1] = 0x6000FF00;
        var level = SpriteMipmaps.prepare(List.of(binary, translucent), 8, 3, true, false);
        if (level != SpriteTransparencyLevel.TRANSLUCENT || binary[1] != null || translucent[1] != null || binary[0][1] != 0) {
            throw new AssertionError("One translucent frame must opt the entire animation out of cutout processing");
        }
        SpriteMipmaps.prepare(List.<int[][]>of(binary), 8, 3, false, false);
        SpriteMipmaps.prepare(List.<int[][]>of(binary), 8, 0, true, false);
        if (binary[1] != null || binary[0][1] != 0) throw new AssertionError("Leave non-terrain and unmipped assets alone");
    }

    private static void checkEmission() {
        int[][] mask = foliage(1);
        SpriteMipmaps.prepare(List.<int[][]>of(mask), 8, 3, true, true);
        for (int pixel : mask[1]) {
            if (pixel != 0x4000FF00) throw new AssertionError("A sparse overlay must retain its emission strength");
        }
        int[][] labPbr = {{0xFE000000, 0, 0, 0}, null};
        SpriteMipmaps.generateLabPbrEmission(labPbr, 2, 1);
        if (labPbr[1][0] != 0x40000000) throw new AssertionError("LabPBR emission must leave material channels neutral");
    }
}
