package org.embeddedt.embeddium.impl.render.chunk.compile;

import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import java.util.ArrayList;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobResult;

public final class ChunkUploadQueue {
    private final Reference2ReferenceOpenHashMap<RenderSection, ChunkJobResult.Success<? extends ChunkTaskOutput>> pending = new Reference2ReferenceOpenHashMap<>();
    private final ArrayList<ChunkJobResult.Success<? extends ChunkTaskOutput>> candidates = new ArrayList<>();
    private final ArrayList<ChunkJobResult.Success<? extends ChunkTaskOutput>> batch = new ArrayList<>();
    private double[] distances = new double[16];

    public void add(ChunkJobResult.Success<? extends ChunkTaskOutput> result) {
        var output = result.output();
        var previous = this.pending.get(output.render);
        if (output.render.isDisposed() || output.render.getLastBuiltFrame() > output.buildTime
                || previous != null && previous.output().buildTime >= output.buildTime) {
            output.delete();
        } else {
            if (previous != null) previous.output().delete();
            this.pending.put(output.render, result);
        }
    }

    public int size() {
        return this.pending.size();
    }

    public ArrayList<ChunkJobResult.Success<? extends ChunkTaskOutput>> take(int limit, double cameraX, double cameraY, double cameraZ) {
        if (!this.batch.isEmpty()) throw new IllegalStateException("Previous upload batch has not been released");
        this.candidates.clear();
        for (var iterator = this.pending.values().iterator(); iterator.hasNext();) {
            var result = iterator.next();
            if (result.output().render.isDisposed()
                    || result.output().render.getLastBuiltFrame() > result.output().buildTime) {
                result.output().delete();
                iterator.remove();
            } else {
                this.candidates.add(result);
            }
        }
        int count = this.candidates.size();
        if (this.distances.length < count) this.distances = new double[Math.max(count, this.distances.length * 2)];
        for (int i = 0; i < count; i++) {
            var section = this.candidates.get(i).output().render;
            double x = section.getCenterX() - cameraX;
            double y = section.getCenterY() - cameraY;
            double z = section.getCenterZ() - cameraZ;
            this.distances[i] = x * x + y * y + z * z;
        }
        int selectedCount = Math.min(Math.max(0, limit), count);
        for (int selected = 0; selected < selectedCount; selected++) {
            int nearest = 0;
            for (int i = 1; i < count; i++) {
                if (this.distances[i] < this.distances[nearest]
                        || this.distances[i] == this.distances[nearest]
                        && comparePosition(this.candidates.get(i).output().render, this.candidates.get(nearest).output().render) < 0) {
                    nearest = i;
                }
            }
            var result = this.candidates.get(nearest);
            this.pending.remove(result.output().render);
            this.batch.add(result);
            count--;
            this.candidates.set(nearest, this.candidates.get(count));
            this.candidates.remove(count);
            this.distances[nearest] = this.distances[count];
        }
        this.candidates.clear();
        return this.batch;
    }

    public void releaseBatch() {
        for (var result : this.batch) result.output().delete();
        this.batch.clear();
    }

    public void clear() {
        this.releaseBatch();
        for (var result : this.pending.values()) result.output().delete();
        this.pending.clear();
        this.candidates.clear();
    }

    private static int comparePosition(RenderSection left, RenderSection right) {
        int x = Integer.compare(left.getChunkX(), right.getChunkX());
        if (x != 0) return x;
        int y = Integer.compare(left.getChunkY(), right.getChunkY());
        return y != 0 ? y : Integer.compare(left.getChunkZ(), right.getChunkZ());
    }
}
