package org.taumc.celeritas.impl.render.light;

import java.nio.FloatBuffer;

public final class DynamicLightFrame {
    public static final int MAX_LIGHTS = 32;
    public static final double MAX_DISTANCE = 64.0;
    public static final double LIGHT_RADIUS = 7.75;
    private static final double LIGHT_RADIUS_SQUARED = LIGHT_RADIUS * LIGHT_RADIUS;
    private static final double RECEIVER_DISTANCE_SQUARED = (MAX_DISTANCE + LIGHT_RADIUS) * (MAX_DISTANCE + LIGHT_RADIUS);

    private final float[] lights = new float[MAX_LIGHTS * 4];
    private final double[] distancesSquared = new double[MAX_LIGHTS];
    private final long[] insertionOrder = new long[MAX_LIGHTS];
    private double cameraX;
    private double cameraY;
    private double cameraZ;
    private int lightCount;
    private int farthestIndex;
    private long nextInsertionOrder;

    public void reset(double cameraX, double cameraY, double cameraZ) {
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.lightCount = 0;
        this.farthestIndex = 0;
        this.nextInsertionOrder = 0;
    }

    public void offer(double worldX, double worldY, double worldZ, int luminance) {
        if (luminance <= 0 || !Double.isFinite(worldX) || !Double.isFinite(worldY) || !Double.isFinite(worldZ)) {
            return;
        }

        double x = worldX - this.cameraX;
        double y = worldY - this.cameraY;
        double z = worldZ - this.cameraZ;
        double distanceSquared = x * x + y * y + z * z;
        if (!(distanceSquared <= MAX_DISTANCE * MAX_DISTANCE)) {
            return;
        }

        int index;
        if (this.lightCount < MAX_LIGHTS) {
            index = this.lightCount++;
        } else {
            if (distanceSquared >= this.distancesSquared[this.farthestIndex]) {
                return;
            }
            index = this.farthestIndex;
        }

        int offset = index * 4;
        this.lights[offset] = (float) x;
        this.lights[offset + 1] = (float) y;
        this.lights[offset + 2] = (float) z;
        this.lights[offset + 3] = Math.min(luminance, 15);
        this.distancesSquared[index] = distanceSquared;
        this.insertionOrder[index] = this.nextInsertionOrder++;

        if (index == this.farthestIndex) {
            this.farthestIndex = 0;
            for (int i = 1; i < this.lightCount; i++) {
                double farthestDistance = this.distancesSquared[this.farthestIndex];
                if (this.distancesSquared[i] > farthestDistance
                        || (this.distancesSquared[i] == farthestDistance
                        && this.insertionOrder[i] > this.insertionOrder[this.farthestIndex])) {
                    this.farthestIndex = i;
                }
            }
        } else if (distanceSquared >= this.distancesSquared[this.farthestIndex]) {
            this.farthestIndex = index;
        }
    }

    public int getLightCount() {
        return this.lightCount;
    }

    public int getCombinedLight(double worldX, double worldY, double worldZ, int packedLight) {
        int blockLight = packedLight & 0xFFFF;
        if (this.lightCount == 0 || blockLight >= 240
                || !Double.isFinite(worldX) || !Double.isFinite(worldY) || !Double.isFinite(worldZ)) {
            return packedLight;
        }

        double x = worldX - this.cameraX;
        double y = worldY - this.cameraY;
        double z = worldZ - this.cameraZ;
        if (x * x + y * y + z * z > RECEIVER_DISTANCE_SQUARED) {
            return packedLight;
        }

        for (int offset = 0, end = this.lightCount * 4; offset < end; offset += 4) {
            double dx = x - this.lights[offset];
            double dy = y - this.lights[offset + 1];
            double dz = z - this.lights[offset + 2];
            double distanceSquared = dx * dx + dy * dy + dz * dz;
            if (distanceSquared < LIGHT_RADIUS_SQUARED) {
                int contribution = (int) (this.lights[offset + 3]
                        * (1.0 - Math.sqrt(distanceSquared) / LIGHT_RADIUS) * 16.0);
                blockLight = Math.max(blockLight, contribution);
                if (blockLight >= 240) {
                    break;
                }
            }
        }

        return (packedLight & 0xFFFF0000) | blockLight;
    }

    public void writeTo(FloatBuffer target) {
        target.put(this.lights, 0, this.lightCount * 4);
    }
}
