package org.taumc.celeritas.impl.render.terrain.ctm;

import java.util.Arrays;

final class CtmLayout {
    private static final byte[] HORIZONTAL = {3, 2, 0, 1};
    private static final byte[] VERTICAL = {3, 0, 2, 1};
    private static final byte[] CTM = new byte[256];
    private static final byte[] OVERLAY = new byte[256 * 4];

    static {
        int[] masksByTile = {
                0x00, 0x02, 0x03, 0x01, 0x0a, 0x09, 0x0e, 0x0b, 0x2f, 0x8f, 0x5f, 0x3f,
                0x08, 0x8a, 0xcb, 0x49, 0x06, 0x05, 0x07, 0x0d, 0x1f, 0x4f, 0xcf, 0xaf,
                0x0c, 0xae, 0xff, 0x5d, 0x8e, 0x4b, 0x2e, 0x8b, 0x7f, 0xbf, 0x6f, 0x9f,
                0x04, 0x26, 0x37, 0x15, 0x27, 0x1d, 0x17, 0x4d, 0xdf, 0xef, 0x0f
        };
        for (int tile = 0; tile < masksByTile.length; tile++) {
            CTM[masksByTile[tile]] = (byte) tile;
        }

        byte[] sideTiles = {-1, 9, 7, 9, 15, 11, 10, 13, 1, 4, 3, 5, 15, 6, 12, 8};
        byte[] cornerTiles = {16, 14, 2, 0};
        Arrays.fill(OVERLAY, (byte) -1);
        for (int mask = 0; mask < CTM.length; mask++) {
            int sides = mask & 15;
            int offset = mask * 4;
            if (sides != 0) {
                OVERLAY[offset++] = sideTiles[sides];
                if (sides == 3) {
                    OVERLAY[offset++] = sideTiles[2];
                } else if (sides == 12) {
                    OVERLAY[offset++] = sideTiles[8];
                }
            }

            int connected = sides;
            for (int quadrant = 0; quadrant < 4; quadrant++) {
                int corner = 16 << quadrant;
                if ((mask & corner) == 0) {
                    continue;
                }
                int adjacent = (1 << (quadrant & 1)) | (4 << (quadrant >> 1));
                if ((sides & adjacent) == adjacent) {
                    connected |= corner;
                } else if ((sides & adjacent) == 0) {
                    OVERLAY[offset++] = cornerTiles[quadrant];
                }
            }
            CTM[mask] = CTM[connected];
        }
    }

    private CtmLayout() {
    }

    static int ctm(int mask) {
        return CTM[mask];
    }

    static int horizontal(int mask) {
        return HORIZONTAL[mask & 3];
    }

    static int vertical(int mask) {
        return VERTICAL[(mask >> 2) & 3];
    }

    static int horizontalVertical(int mask) {
        return (mask & 3) == 0 && (mask & 12) != 0 ? vertical(mask) + 4 : horizontal(mask);
    }

    static int verticalHorizontal(int mask) {
        return (mask & 12) == 0 && (mask & 3) != 0 ? horizontal(mask) + 4 : vertical(mask);
    }

    static int compact(int mask, int quadrant) {
        boolean horizontal = (mask & (1 << (quadrant & 1))) != 0;
        boolean vertical = (mask & (4 << (quadrant >> 1))) != 0;
        if (!horizontal) {
            return vertical ? 2 : 0;
        }
        if (!vertical) {
            return 3;
        }
        return (mask & (16 << quadrant)) != 0 ? 1 : 4;
    }

    static int overlay(int mask, int slot) {
        return slot < 4 ? OVERLAY[mask * 4 + slot] : -1;
    }
}
