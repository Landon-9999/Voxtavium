package org.taumc.celeritas.impl.render.light;

import java.nio.FloatBuffer;
import java.util.Arrays;

public final class DynamicLightFrame {
    public static final int MIN_LIGHT_LIMIT = 32;
    public static final int DEFAULT_LIGHT_LIMIT = 128;
    public static final int MAX_LIGHTS = 512;
    public static final float DEFAULT_LIGHT_RADIUS = 7.75F;
    static final int LEAF_SIZE = 8;
    private static final int LINEAR_CPU_LIMIT = 32;

    private final float[] sources = new float[MAX_LIGHTS * 5];
    private final double[] distancesSquared = new double[MAX_LIGHTS];
    private final int[] insertionOrder = new int[MAX_LIGHTS];
    private final int[] heap = new int[MAX_LIGHTS];
    private final long[] spatialOrder = new long[MAX_LIGHTS];
    private float[] data = new float[maxVectors(MAX_LIGHTS) * 4];
    private float[] scratch = new float[data.length];
    private int dataSize;
    private int packedCount;
    private double cameraX;
    private double cameraY;
    private double cameraZ;
    private int lightCount;
    private int lightLimit = DEFAULT_LIGHT_LIMIT;
    private double sourceDistanceSquared;
    private double receiverDistanceSquared;
    private boolean dirty;
    private long version;
    private int nextInsertionOrder;

    static int maxVectors(int limit) {
        int leaves = Integer.highestOneBit((limit - 1) / LEAF_SIZE) << 1;
        return limit + (limit + 3) / 4 + 2 * Math.max(0, 2 * leaves - 1);
    }

    public void reset(double cameraX, double cameraY, double cameraZ, int lightLimit, double maxDistance) {
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.lightLimit = clampLightLimit(lightLimit);
        this.sourceDistanceSquared = maxDistance * maxDistance;
        this.lightCount = 0;
        this.nextInsertionOrder = 0;
        this.dirty = true;
    }

    public static int clampLightLimit(int value) {
        return Math.clamp(value, MIN_LIGHT_LIMIT, MAX_LIGHTS);
    }

    public long getVersion() {
        prepareData();
        return this.version;
    }

    public double getReceiverDistanceSquared() {
        prepareData();
        return this.receiverDistanceSquared;
    }

    boolean accepts(double worldX, double worldY, double worldZ) {
        double distance = distanceSquared(worldX, worldY, worldZ);
        return distance <= this.sourceDistanceSquared
                && (this.lightCount < this.lightLimit || distance < this.distancesSquared[this.heap[0]]);
    }

    private double distanceSquared(double worldX, double worldY, double worldZ) {
        double x = worldX - this.cameraX;
        double y = worldY - this.cameraY;
        double z = worldZ - this.cameraZ;
        return x * x + y * y + z * z;
    }

    public void offer(double worldX, double worldY, double worldZ, int luminance, float radius) {
        if (luminance <= 0 || !Float.isFinite(radius) || radius <= 0.0F) return;
        double distance = distanceSquared(worldX, worldY, worldZ);
        if (!(distance <= this.sourceDistanceSquared)) return;

        boolean full = this.lightCount == this.lightLimit;
        int index;
        if (full) {
            index = this.heap[0];
            if (distance >= this.distancesSquared[index]) return;
        } else {
            index = this.lightCount++;
        }
        int offset = index * 5;
        this.sources[offset] = (float) (worldX - this.cameraX);
        this.sources[offset + 1] = (float) (worldY - this.cameraY);
        this.sources[offset + 2] = (float) (worldZ - this.cameraZ);
        this.sources[offset + 3] = Math.min(luminance, 15);
        this.sources[offset + 4] = radius;
        this.dirty = true;
        this.distancesSquared[index] = distance;
        this.insertionOrder[index] = this.nextInsertionOrder++;
        if (full) {
            siftDown(0);
        } else if (this.lightCount == this.lightLimit) {
            for (int i = 0; i < this.lightCount; i++) this.heap[i] = i;
            for (int i = this.lightCount / 2 - 1; i >= 0; i--) siftDown(i);
        }
    }

    private boolean farther(int a, int b) {
        return this.distancesSquared[a] > this.distancesSquared[b]
                || this.distancesSquared[a] == this.distancesSquared[b] && this.insertionOrder[a] > this.insertionOrder[b];
    }

    private void siftDown(int parent) {
        int index = this.heap[parent];
        while (parent < this.lightCount / 2) {
            int child = parent * 2 + 1;
            if (child + 1 < this.lightCount && farther(this.heap[child + 1], this.heap[child])) child++;
            if (!farther(this.heap[child], index)) break;
            this.heap[parent] = this.heap[child];
            parent = child;
        }
        this.heap[parent] = index;
    }

    public int getLightCount() {
        return this.lightCount;
    }

    private static int mortonAxis(float position) {
        int bits = Math.clamp((int) Math.floor(position * 2.0) + 512, 0, 1023);
        bits = (bits | bits << 16) & 0x030000FF;
        bits = (bits | bits << 8) & 0x0300F00F;
        bits = (bits | bits << 4) & 0x030C30C3;
        return (bits | bits << 2) & 0x09249249;
    }

    private void prepareData() {
        if (!this.dirty) return;
        this.dirty = false;
        int count = this.lightCount;
        if (count > LEAF_SIZE) {
            for (int i = 0; i < count; i++) {
                int offset = i * 5;
                int key = mortonAxis(this.sources[offset]) | mortonAxis(this.sources[offset + 1]) << 1
                        | mortonAxis(this.sources[offset + 2]) << 2;
                this.spatialOrder[i] = (long) key << 32 | i;
            }
            Arrays.sort(this.spatialOrder, 0, count);
        }
        int radii = count * 4;
        double reach = 0;
        for (int i = 0; i < count; i++) {
            int offset = (count > LEAF_SIZE ? (int) this.spatialOrder[i] : i) * 5;
            System.arraycopy(this.sources, offset, this.scratch, i * 4, 4);
            float radius = this.sources[offset + 4];
            this.scratch[radii + i] = radius;
            double x = this.sources[offset], y = this.sources[offset + 1], z = this.sources[offset + 2];
            reach = Math.max(reach, Math.sqrt(x * x + y * y + z * z) + radius);
        }
        this.receiverDistanceSquared = reach * reach;
        int end = radii + ((count + 3) & ~3);
        Arrays.fill(this.scratch, radii + count, end, 0.0F);
        if (count > LEAF_SIZE) end = buildRegion(0, count, end);
        if (count != this.packedCount || !Arrays.equals(this.data, 0, this.dataSize, this.scratch, 0, end)) {
            float[] previous = this.data;
            this.data = this.scratch;
            this.scratch = previous;
            this.packedCount = count;
            this.dataSize = end;
            this.version++;
        }
    }

    private int buildRegion(int first, int end, int node) {
        float[] out = this.scratch;
        int next = node + 8;
        if (end - first <= LEAF_SIZE) {
            for (int axis = 0; axis < 3; axis++) {
                float min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
                for (int i = first; i < end; i++) {
                    float center = out[i * 4 + axis];
                    float radius = out[this.lightCount * 4 + i];
                    min = Math.min(min, center - radius);
                    max = Math.max(max, center + radius);
                }
                out[node + axis] = Math.nextDown(min);
                out[node + 4 + axis] = Math.nextUp(max);
            }
        } else {
            int middle = (first + end) >>> 1;
            int left = next;
            int right = buildRegion(first, middle, left);
            next = buildRegion(middle, end, right);
            for (int axis = 0; axis < 3; axis++) {
                out[node + axis] = Math.min(out[left + axis], out[right + axis]);
                out[node + 4 + axis] = Math.max(out[left + 4 + axis], out[right + 4 + axis]);
            }
        }
        out[node + 3] = end;
        out[node + 7] = next / 4;
        return next;
    }

    public int getCombinedLight(double worldX, double worldY, double worldZ, int packedLight) {
        int blockLight = packedLight & 0xFFFF;
        if (this.lightCount == 0 || blockLight >= 240) return packedLight;
        double x = worldX - this.cameraX;
        double y = worldY - this.cameraY;
        double z = worldZ - this.cameraZ;
        if (this.dirty) prepareData();
        if (this.lightCount > 1 && !(x * x + y * y + z * z <= this.receiverDistanceSquared)) return packedLight;
        int result = this.lightCount <= LINEAR_CPU_LIMIT
                ? sampleRange(x, y, z, blockLight, 0, this.lightCount)
                : sampleRegions(x, y, z, blockLight);
        return (packedLight & 0xFFFF0000) | result;
    }

    private int sampleRegions(double x, double y, double z, int blockLight) {
        float[] lights = this.data;
        int node = this.lightCount * 4 + ((this.lightCount + 3) & ~3);
        int first = 0;
        while (first < this.lightCount) {
            int end = (int) lights[node + 3];
            if (x < lights[node] || x > lights[node + 4] || y < lights[node + 1] || y > lights[node + 5]
                    || z < lights[node + 2] || z > lights[node + 6]) {
                first = end;
                node = (int) lights[node + 7] * 4;
                continue;
            }
            node += 8;
            if (end - first > LEAF_SIZE) continue;
            blockLight = sampleRange(x, y, z, blockLight, first, end);
            if (blockLight >= 240) break;
            first = end;
        }
        return blockLight;
    }

    private int sampleRange(double x, double y, double z, int blockLight, int first, int end) {
        float[] lights = this.data;
        int radii = this.lightCount * 4;
        for (int offset = first * 4, stop = end * 4; offset < stop; offset += 4) {
            double dx = x - lights[offset];
            double dy = y - lights[offset + 1];
            double dz = z - lights[offset + 2];
            double distanceSquared = dx * dx + dy * dy + dz * dz;
            double radius = lights[radii + (offset >> 2)];
            if (distanceSquared < radius * radius) {
                int contribution = (int) (lights[offset + 3] * (1.0 - Math.sqrt(distanceSquared) / radius) * 16.0);
                blockLight = Math.max(blockLight, contribution);
                if (blockLight >= 240) break;
            }
        }
        return blockLight;
    }

    int dataSize() {
        prepareData();
        return this.dataSize;
    }

    public void writeTo(FloatBuffer target) {
        prepareData();
        target.put(this.data, 0, this.dataSize);
    }
}
