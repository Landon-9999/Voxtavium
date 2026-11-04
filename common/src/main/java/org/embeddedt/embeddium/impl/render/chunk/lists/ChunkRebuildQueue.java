package org.embeddedt.embeddium.impl.render.chunk.lists;

import org.embeddedt.embeddium.impl.render.chunk.RenderSection;

import java.util.AbstractQueue;
import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;

public final class ChunkRebuildQueue extends AbstractQueue<RenderSection> {
    private RenderSection[] sections = new RenderSection[0];
    private double[] distances = new double[0];
    private int size;
    private int modificationCount;
    private double cameraX;
    private double cameraY;
    private double cameraZ;
    private boolean farthestFirst;

    public ChunkRebuildQueue() {
    }

    ChunkRebuildQueue(double cameraX, double cameraY, double cameraZ, boolean farthestFirst) {
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.farthestFirst = farthestFirst;
    }

    public void prioritize(double cameraX, double cameraY, double cameraZ) {
        if (!this.farthestFirst && this.cameraX == cameraX && this.cameraY == cameraY && this.cameraZ == cameraZ) {
            return;
        }
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.farthestFirst = false;
        for (int i = 0; i < this.size; i++) {
            this.distances[i] = this.distanceSquared(this.sections[i]);
        }
        for (int i = (this.size >>> 1) - 1; i >= 0; i--) {
            this.siftDown(i, this.sections[i], this.distances[i]);
        }
        this.modificationCount++;
    }

    private double distanceSquared(RenderSection section) {
        double dx = section.getCenterX() - this.cameraX;
        double dy = section.getCenterY() - this.cameraY;
        double dz = section.getCenterZ() - this.cameraZ;
        return dx * dx + dy * dy + dz * dz;
    }

    private static int compare(RenderSection left, double leftDistance, RenderSection right, double rightDistance) {
        int result = Double.compare(leftDistance, rightDistance);
        if (result == 0) {
            result = Integer.compare(left.getChunkX(), right.getChunkX());
        }
        if (result == 0) {
            result = Integer.compare(left.getChunkY(), right.getChunkY());
        }
        if (result == 0) {
            result = Integer.compare(left.getChunkZ(), right.getChunkZ());
        }
        return result;
    }

    private int compareHeap(RenderSection left, double leftDistance, RenderSection right, double rightDistance) {
        int result = compare(left, leftDistance, right, rightDistance);
        return this.farthestFirst ? -result : result;
    }

    void retainNearest(RenderSection section, int limit) {
        Objects.requireNonNull(section);
        if (this.size < limit) {
            this.offer(section);
        } else if (limit > 0) {
            double distance = this.distanceSquared(section);
            if (compare(section, distance, this.sections[0], this.distances[0]) < 0) {
                this.siftDown(0, section, distance);
                this.modificationCount++;
            }
        }
    }

    @Override
    public boolean offer(RenderSection section) {
        Objects.requireNonNull(section);
        if (this.size == this.sections.length) {
            int capacity = Math.max(8, this.size + (this.size >>> 1));
            this.sections = Arrays.copyOf(this.sections, capacity);
            this.distances = Arrays.copyOf(this.distances, capacity);
        }
        this.siftUp(this.size++, section, this.distanceSquared(section));
        this.modificationCount++;
        return true;
    }

    @Override
    public RenderSection peek() {
        return this.size == 0 ? null : this.sections[0];
    }

    @Override
    public RenderSection poll() {
        if (this.size == 0) {
            return null;
        }
        RenderSection section = this.sections[0];
        this.removeAt(0);
        return section;
    }

    @Override
    public boolean remove(Object section) {
        for (int i = 0; i < this.size; i++) {
            if (this.sections[i].equals(section)) {
                this.removeAt(i);
                return true;
            }
        }
        return false;
    }

    private void removeAt(int index) {
        int last = --this.size;
        RenderSection section = this.sections[last];
        double distance = this.distances[last];
        this.sections[last] = null;
        if (index < last && this.siftDown(index, section, distance) == index) {
            this.siftUp(index, section, distance);
        }
        this.modificationCount++;
    }

    private void siftUp(int index, RenderSection section, double distance) {
        while (index > 0) {
            int parent = (index - 1) >>> 1;
            if (this.compareHeap(section, distance, this.sections[parent], this.distances[parent]) >= 0) {
                break;
            }
            this.sections[index] = this.sections[parent];
            this.distances[index] = this.distances[parent];
            index = parent;
        }
        this.sections[index] = section;
        this.distances[index] = distance;
    }

    private int siftDown(int index, RenderSection section, double distance) {
        int half = this.size >>> 1;
        while (index < half) {
            int child = (index << 1) + 1;
            int right = child + 1;
            if (right < this.size && this.compareHeap(this.sections[right], this.distances[right],
                    this.sections[child], this.distances[child]) < 0) {
                child = right;
            }
            if (this.compareHeap(section, distance, this.sections[child], this.distances[child]) <= 0) {
                break;
            }
            this.sections[index] = this.sections[child];
            this.distances[index] = this.distances[child];
            index = child;
        }
        this.sections[index] = section;
        this.distances[index] = distance;
        return index;
    }

    @Override
    public int size() {
        return this.size;
    }

    @Override
    public void clear() {
        Arrays.fill(this.sections, 0, this.size, null);
        this.size = 0;
        this.modificationCount++;
    }

    @Override
    public Iterator<RenderSection> iterator() {
        return new Iterator<>() {
            private final int expectedModificationCount = ChunkRebuildQueue.this.modificationCount;
            private int index;

            @Override
            public boolean hasNext() {
                this.checkForModification();
                return this.index < ChunkRebuildQueue.this.size;
            }

            @Override
            public RenderSection next() {
                this.checkForModification();
                if (this.index == ChunkRebuildQueue.this.size) {
                    throw new NoSuchElementException();
                }
                return ChunkRebuildQueue.this.sections[this.index++];
            }

            private void checkForModification() {
                if (this.expectedModificationCount != ChunkRebuildQueue.this.modificationCount) {
                    throw new ConcurrentModificationException();
                }
            }
        };
    }
}
