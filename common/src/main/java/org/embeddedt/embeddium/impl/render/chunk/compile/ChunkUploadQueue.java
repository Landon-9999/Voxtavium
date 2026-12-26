package org.embeddedt.embeddium.impl.render.chunk.compile;

import it.unimi.dsi.fastutil.objects.Reference2IntLinkedOpenHashMap;
import java.util.ArrayList;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobResult;

public final class ChunkUploadQueue {
    private static final int OLDEST_UPLOAD_INTERVAL = 4;
    private final Reference2IntLinkedOpenHashMap<RenderSection> indices = new Reference2IntLinkedOpenHashMap<>();
    private final ArrayList<ChunkJobResult.Success<? extends ChunkTaskOutput>> pending = new ArrayList<>();
    private final ArrayList<ChunkJobResult.Success<? extends ChunkTaskOutput>> batch = new ArrayList<>();
    private int ordinaryCount;
    private int constrainedBatches;
    private RenderSection[] nearest = new RenderSection[0];
    private double[] distances = new double[0];

    public ChunkUploadQueue() {
        this.indices.defaultReturnValue(-1);
    }

    public void add(ChunkJobResult.Success<? extends ChunkTaskOutput> result) {
        this.add(result, false);
    }

    public void addUrgent(ChunkJobResult.Success<? extends ChunkTaskOutput> result) {
        this.add(result, true);
    }

    private void add(ChunkJobResult.Success<? extends ChunkTaskOutput> result, boolean urgent) {
        var output = result.output();
        int index = this.indices.getInt(output.render);
        var previous = index < 0 ? null : this.pending.get(index).output();
        if (previous == output) return;
        if (isStale(output) || previous != null && previous.buildTime >= output.buildTime) {
            output.delete();
            return;
        }
        if (previous != null) {
            previous.delete();
        } else {
            index = this.pending.size();
            this.pending.add(result);
        }
        if (urgent == (index < this.ordinaryCount)) {
            int boundary = urgent ? --this.ordinaryCount : this.ordinaryCount++;
            if (index != boundary) this.set(index, this.pending.get(boundary));
            index = boundary;
        }
        this.set(index, result);
    }

    private void set(int index, ChunkJobResult.Success<? extends ChunkTaskOutput> result) {
        this.pending.set(index, result);
        this.indices.put(result.output().render, index);
    }

    private static boolean isStale(ChunkTaskOutput output) {
        return output.render.isDisposed() || output.render.getLastBuiltFrame() >= output.buildTime
                || output.render.getLastSubmittedFrame() > output.buildTime;
    }

    public int size() {
        return this.pending.size();
    }

    public int ordinarySize() {
        return this.ordinaryCount;
    }

    public ArrayList<ChunkJobResult.Success<? extends ChunkTaskOutput>> take(int limit, double cameraX, double cameraY, double cameraZ) {
        if (!this.batch.isEmpty()) throw new IllegalStateException("Previous upload batch has not been released");
        limit = Math.max(0, limit);
        if (limit >= this.ordinaryCount) {
            for (int i = this.pending.size() - 1; i >= 0; i--) this.takeCurrent(this.pending.get(i));
            this.clearPending();
            return this.batch;
        }
        while (this.pending.size() > this.ordinaryCount) {
            var result = this.pending.remove(this.pending.size() - 1);
            this.indices.removeInt(result.output().render);
            this.takeCurrent(result);
        }
        if (limit > 0 && ++this.constrainedBatches == OLDEST_UPLOAD_INTERVAL) {
            this.constrainedBatches = 0;
            while (this.ordinaryCount > 0) {
                if (this.takeCurrent(this.removeOrdinary(this.indices.firstKey()))) {
                    limit--;
                    break;
                }
            }
        }
        if (this.nearest.length < limit) {
            int capacity = Math.max(limit, Math.max(8, this.nearest.length * 2));
            this.nearest = new RenderSection[capacity];
            this.distances = new double[capacity];
        }
        int count = 0;
        for (int i = this.ordinaryCount - 1; i >= 0; i--) {
            var output = this.pending.get(i).output();
            var section = output.render;
            if (isStale(output)) {
                this.removeOrdinary(section);
                output.delete();
                continue;
            }
            if (limit == 0) continue;
            double x = section.getCenterX() - cameraX;
            double y = section.getCenterY() - cameraY;
            double z = section.getCenterZ() - cameraZ;
            double distance = x * x + y * y + z * z;
            if (count < limit) {
                this.nearest[count] = section;
                this.distances[count++] = distance;
                if (count == limit) {
                    for (int parent = (count >>> 1) - 1; parent >= 0; parent--) {
                        this.siftDown(parent, count, this.nearest[parent], this.distances[parent]);
                    }
                }
            } else if (compare(section, distance, this.nearest[0], this.distances[0]) < 0) {
                this.siftDown(0, count, section, distance);
            }
        }
        if (count < this.ordinaryCount) {
            for (int last = count - 1; last > 0; last--) {
                var farthest = this.nearest[0];
                this.siftDown(0, last, this.nearest[last], this.distances[last]);
                this.nearest[last] = farthest;
            }
        }
        for (int i = 0; i < count; i++) {
            this.batch.add(this.removeOrdinary(this.nearest[i]));
            this.nearest[i] = null;
        }
        return this.batch;
    }

    private boolean takeCurrent(ChunkJobResult.Success<? extends ChunkTaskOutput> result) {
        if (isStale(result.output())) {
            result.output().delete();
            return false;
        }
        this.batch.add(result);
        return true;
    }

    private ChunkJobResult.Success<? extends ChunkTaskOutput> removeOrdinary(RenderSection section) {
        int index = this.indices.removeInt(section);
        var result = this.pending.get(index);
        var tail = this.pending.remove(--this.ordinaryCount);
        if (index != this.ordinaryCount) this.set(index, tail);
        return result;
    }

    private void siftDown(int index, int size, RenderSection section, double distance) {
        int half = size >>> 1;
        while (index < half) {
            int child = (index << 1) + 1;
            int right = child + 1;
            if (right < size && compare(this.nearest[right], this.distances[right],
                    this.nearest[child], this.distances[child]) > 0) {
                child = right;
            }
            if (compare(section, distance, this.nearest[child], this.distances[child]) >= 0) break;
            this.nearest[index] = this.nearest[child];
            this.distances[index] = this.distances[child];
            index = child;
        }
        this.nearest[index] = section;
        this.distances[index] = distance;
    }

    private static int compare(RenderSection left, double leftDistance, RenderSection right, double rightDistance) {
        int distance = Double.compare(leftDistance, rightDistance);
        if (distance != 0) return distance;
        int x = Integer.compare(left.getChunkX(), right.getChunkX());
        if (x != 0) return x;
        int y = Integer.compare(left.getChunkY(), right.getChunkY());
        return y != 0 ? y : Integer.compare(left.getChunkZ(), right.getChunkZ());
    }

    public void releaseBatch() {
        for (int i = 0; i < this.batch.size(); i++) this.batch.get(i).output().delete();
        this.batch.clear();
    }

    public void clear() {
        this.releaseBatch();
        for (int i = 0; i < this.pending.size(); i++) this.pending.get(i).output().delete();
        this.clearPending();
    }

    private void clearPending() {
        this.pending.clear();
        this.indices.clear();
        this.ordinaryCount = 0;
        this.constrainedBatches = 0;
    }
}
