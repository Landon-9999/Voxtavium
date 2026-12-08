package org.taumc.celeritas.impl.render.cloud;

import java.awt.image.BufferedImage;

final class CloudMesh {
    static final int PERIOD = 256;
    static final int STEP = 8;
    static final int DEFAULT_RADIUS = 32;
    static final int BOTTOM = 0;
    static final int TOP = 1;
    static final int X = 2;
    static final int Z = 3;
    static final int FACE_COUNT = 4;
    static final float OPACITY = 0.8F;

    private static final int EMPTY = 0;
    private static final int MIXED = 1;
    private static final int FULL = 2;
    private static final int MIN_VISIBLE_ALPHA = (int) (0.1F / OPACITY * 255.0F) + 1;

    private final byte[] cells = new byte[PERIOD * PERIOD];

    CloudMesh(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        for (int z = 0; z < PERIOD; z++) {
            int z0 = z * height / PERIOD;
            int z1 = ((z + 1) * height + PERIOD - 1) / PERIOD;
            for (int x = 0; x < PERIOD; x++) {
                int x0 = x * width / PERIOD;
                int x1 = ((x + 1) * width + PERIOD - 1) / PERIOD;
                boolean visible = false;
                boolean full = true;
                for (int dz = z0; dz < z1 && !(visible && !full); dz++) {
                    for (int dx = x0; dx < x1; dx++) {
                        boolean covered = (pixels[dz * width + dx] >>> 24) >= MIN_VISIBLE_ALPHA;
                        visible |= covered;
                        full &= covered;
                        if (visible && !full) break;
                    }
                }
                this.cells[z * PERIOD + x] = (byte) (full ? FULL : visible ? MIXED : EMPTY);
            }
        }
    }

    static int anchor(int coordinate) {
        return Math.floorDiv(coordinate, STEP) * STEP;
    }

    static int wrap(int coordinate) {
        return coordinate & (PERIOD - 1);
    }

    private int cell(int x, int z) {
        return this.cells[wrap(z) * PERIOD + wrap(x)];
    }

    private boolean exposed(int x, int z, int dx, int dz) {
        int here = this.cell(x, z);
        int adjacent = this.cell(x + dx, z + dz);
        return here != EMPTY && (adjacent == EMPTY
                || adjacent == MIXED && (here == FULL || dx + dz > 0));
    }

    void emit(int originX, int originZ, int radius, int face, boolean mergeFaces, QuadConsumer out) {
        if (face == X || face == Z) {
            for (int direction = -1; direction <= 1; direction += 2) {
                this.emitSides(originX, originZ, radius, face == X, direction, mergeFaces, out);
            }
            return;
        }
        int end = radius + STEP;
        for (int z = -radius; z < end; z++) {
            for (int x = -radius; x < end; ) {
                int next = x + 1;
                if (this.cell(originX + x, originZ + z) != EMPTY) {
                    while (mergeFaces && next < end && this.cell(originX + next, originZ + z) != EMPTY) next++;
                    out.accept(x, z, next, z + 1, face == TOP ? 1 : -1);
                }
                x = next;
            }
        }
    }

    private void emitSides(int originX, int originZ, int radius, boolean xFaces, int direction, boolean mergeFaces, QuadConsumer out) {
        int end = radius + STEP;
        int dx = xFaces ? direction : 0;
        int dz = xFaces ? 0 : direction;
        for (int major = -radius; major < end; major++) {
            for (int start = -radius; start < end; ) {
                int x = originX + (xFaces ? major : start);
                int z = originZ + (xFaces ? start : major);
                int next = start + 1;
                if (this.exposed(x, z, dx, dz)) {
                    while (mergeFaces && next < end && this.exposed(x + (xFaces ? 0 : next - start),
                            z + (xFaces ? next - start : 0), dx, dz)) next++;
                    if (xFaces) {
                        out.accept(major, start, major + 1, next, direction);
                    } else {
                        out.accept(start, major, next, major + 1, direction);
                    }
                }
                start = next;
            }
        }
    }

    @FunctionalInterface
    interface QuadConsumer {
        void accept(int x0, int z0, int x1, int z1, int direction);
    }
}
