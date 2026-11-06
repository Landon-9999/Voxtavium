package org.taumc.celeritas.impl.render.light;

import java.nio.FloatBuffer;

public final class DynamicLightFrame {
    public static final int MIN_LIGHT_LIMIT = 32;
    public static final int DEFAULT_LIGHT_LIMIT = 128;
    public static final int MAX_LIGHTS = 512;
    public static final float DEFAULT_LIGHT_RADIUS = 7.75F;

    private final float[] lights = new float[MAX_LIGHTS * 4];
    private final float[] radii = new float[MAX_LIGHTS];
    private final double[] distancesSquared = new double[MAX_LIGHTS];
    private final long[] insertionOrder = new long[MAX_LIGHTS];
    private double cameraX;
    private double cameraY;
    private double cameraZ;
    private int lightCount;
    private int lightLimit = DEFAULT_LIGHT_LIMIT;
    private double sourceDistanceSquared;
    private double sourceDistance;
    private double receiverDistanceSquared;
    private boolean receiverDistanceDirty;
    private long version;
    private int farthestIndex;
    private long nextInsertionOrder;

    public void reset(double cameraX, double cameraY, double cameraZ, int lightLimit, double maxDistance) {
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.lightLimit = clampLightLimit(lightLimit);
        this.sourceDistanceSquared = maxDistance * maxDistance;
        this.sourceDistance = maxDistance;
        this.receiverDistanceSquared = 0.0;
        this.receiverDistanceDirty = false;
        this.version++;
        this.lightCount = 0;
        this.farthestIndex = 0;
        this.nextInsertionOrder = 0;
    }

    public static int clampLightLimit(int value) {
        return Math.clamp(value, MIN_LIGHT_LIMIT, MAX_LIGHTS);
    }

    public long getVersion() {
        return this.version;
    }

    public double getReceiverDistanceSquared() {
        if (this.receiverDistanceDirty) {
            float maxRadius = 0.0F;
            for (int i = 0; i < this.lightCount; i++) {
                maxRadius = Math.max(maxRadius, this.radii[i]);
            }
            double receiverDistance = this.sourceDistance + maxRadius;
            this.receiverDistanceSquared = receiverDistance * receiverDistance;
            this.receiverDistanceDirty = false;
        }
        return this.receiverDistanceSquared;
    }

    public void offer(double worldX, double worldY, double worldZ, int luminance, float radius) {
        if (luminance <= 0 || !Float.isFinite(radius) || radius <= 0.0F
                || !Double.isFinite(worldX) || !Double.isFinite(worldY) || !Double.isFinite(worldZ)) {
            return;
        }

        double x = worldX - this.cameraX;
        double y = worldY - this.cameraY;
        double z = worldZ - this.cameraZ;
        double distanceSquared = x * x + y * y + z * z;
        if (!(distanceSquared <= this.sourceDistanceSquared)) {
            return;
        }

        int index;
        if (this.lightCount < this.lightLimit) {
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
        this.radii[index] = radius;
        this.receiverDistanceDirty = true;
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
        if (x * x + y * y + z * z > this.getReceiverDistanceSquared()) {
            return packedLight;
        }

        for (int offset = 0, end = this.lightCount * 4; offset < end; offset += 4) {
            double dx = x - this.lights[offset];
            double dy = y - this.lights[offset + 1];
            double dz = z - this.lights[offset + 2];
            double distanceSquared = dx * dx + dy * dy + dz * dz;
            double radius = this.radii[offset >> 2];
            if (distanceSquared < radius * radius) {
                int contribution = (int) (this.lights[offset + 3]
                        * (1.0 - Math.sqrt(distanceSquared) / radius) * 16.0);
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

    public void writeRadiiTo(FloatBuffer target) {
        target.put(this.radii, 0, (this.lightCount + 3) & ~3);
    }
}
