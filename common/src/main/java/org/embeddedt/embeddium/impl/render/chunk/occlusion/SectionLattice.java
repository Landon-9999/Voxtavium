// SPDX-License-Identifier: LGPL-3.0-only

package org.embeddedt.embeddium.impl.render.chunk.occlusion;

import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import org.embeddedt.embeddium.impl.common.util.MathUtil;
import org.embeddedt.embeddium.impl.render.chunk.PackedSectionMetadata;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3ic;

import java.util.Arrays;

public final class SectionLattice {
    static final int FRAME_SHIFT = 8;
    static final int DIR_MASK = 0xFF;
    static final long SENTINEL = Long.MAX_VALUE;
    static final long INITIAL = -1L;
    static final int XYZ_SHIFT = 10;
    static final int XYZ_LOCAL_MASK = (1 << XYZ_SHIFT) - 1;
    static final int[] XYZ_STEP = new int[GraphDirection.COUNT];

    private static final int SLACK = 4;
    private static final int MAX_DIMENSION = 1 << XYZ_SHIFT;
    private static final int MAX_SLOTS = 1 << 22;

    static {
        for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
            XYZ_STEP[direction] = GraphDirection.x(direction) * (1 << (2 * XYZ_SHIFT))
                    + GraphDirection.y(direction) * (1 << XYZ_SHIFT)
                    + GraphDirection.z(direction);
        }
    }

    private final Long2ReferenceMap<RenderSection> sections = new Long2ReferenceOpenHashMap<>();
    private final boolean hasShadowPass;

    final int baseY;
    final int dimY;
    final int[] delta = new int[GraphDirection.COUNT];

    long[] visitState;
    long[] shadowVisitState;
    long[] sectionMeta;
    int[] regionOfCell;
    RenderSection[] latticeSection;
    long[] shadowRoots = new long[0];
    int shadowRootCount;

    int baseX;
    int baseZ;
    int dimX;
    int dimZ;
    int installedCount;

    private int strideX;
    private int strideZ;
    private boolean established;

    private final SnapshotBuffers mainSnapshotBuffers = new SnapshotBuffers();
    private final SnapshotBuffers shadowSnapshotBuffers = new SnapshotBuffers();

    private static final class SnapshotBuffers {
        private final int[][] buffers = new int[2][];
        private int parity;

        private int[] acquire(int length) {
            int slot = this.parity;
            this.parity ^= 1;

            int[] buffer = this.buffers[slot];

            if (buffer == null || buffer.length != length) {
                buffer = new int[length];
                this.buffers[slot] = buffer;
            }

            return buffer;
        }
    }

    public record VisibilitySnapshot(int[] visibleFrames, int baseX, int baseY, int baseZ,
                                     int dimX, int dimY, int dimZ) {
        public static final VisibilitySnapshot EMPTY =
                new VisibilitySnapshot(new int[0], 0, 0, 0, 0, 0, 0);

        public boolean isSectionVisible(int x, int y, int z, int minimumVisibleFrame) {
            int localX = x - this.baseX;
            int localY = y - this.baseY;
            int localZ = z - this.baseZ;

            if (localX < 1 || localX > this.dimX - 2
                    || localY < 1 || localY > this.dimY - 2
                    || localZ < 1 || localZ > this.dimZ - 2) {
                return false;
            }

            int index = (localX * this.dimZ + localZ) * this.dimY + localY;
            return this.visibleFrames[index] >= minimumVisibleFrame;
        }
    }

    public SectionLattice(int minSectionY, int maxSectionY, boolean hasShadowPass) {
        this.baseY = minSectionY - 1;
        this.dimY = maxSectionY - minSectionY + 2;
        this.hasShadowPass = hasShadowPass;

        if (this.dimY > MAX_DIMENSION) {
            throw new IllegalStateException("World height exceeds section lattice limit");
        }
    }

    public void attach(RenderSection section) {
        long key = section.positionAsLong();

        if (this.sections.putIfAbsent(key, section) != null) {
            throw new IllegalStateException("Section already attached to lattice: " + section);
        }

        this.install(section);
    }

    public void detach(RenderSection section) {
        if (!this.sections.remove(section.positionAsLong(), section)) {
            throw new IllegalStateException("Section not attached to lattice: " + section);
        }

        this.uninstall(section);
    }

    public boolean updateSectionMetadata(int x, int y, int z, long packedMetadata) {
        int index = this.installedIndex(x, y, z);

        if (index < 0) {
            return false;
        }

        long previous = this.sectionMeta[index];
        this.sectionMeta[index] = packedMetadata;
        return ((previous ^ packedMetadata) & PackedSectionMetadata.GRAPH_INPUT_MASK) != 0;
    }

    public void ensureWindowCovers(Vector3ic cameraSectionPosition, float searchDistance) {
        int radius = MathUtil.mojfloor(searchDistance / 16.0f);
        int requiredDimension = 2 * (radius + SLACK) + 3;

        if (this.latticeSection == null || requiredDimension > this.dimX) {
            this.allocate(requiredDimension);
        }

        int localX = cameraSectionPosition.x() - this.baseX;
        int localZ = cameraSectionPosition.z() - this.baseZ;
        int reach = radius + 1;

        if (!this.established
                || localX - reach < 1 || localX + reach > this.dimX - 2
                || localZ - reach < 1 || localZ + reach > this.dimZ - 2) {
            int newBaseX = cameraSectionPosition.x() - this.dimX / 2;
            int newBaseZ = cameraSectionPosition.z() - this.dimZ / 2;

            if (this.established) {
                this.shiftRebase(newBaseX, newBaseZ);
            } else {
                this.rebase(newBaseX, newBaseZ);
            }

            this.established = true;
        }
    }

    public @Nullable RenderSection getRenderSection(int x, int y, int z) {
        return this.sections.get(PositionUtil.packSection(x, y, z));
    }

    RenderSection sectionAt(int latticeIndex) {
        return this.latticeSection[latticeIndex];
    }

    void clearShadowRoots() {
        this.shadowRootCount = 0;
    }

    void recordShadowRoot(int latticeIndex, int packedPosition) {
        if (!this.hasShadowPass) {
            return;
        }

        if (this.shadowRootCount >= this.shadowRoots.length) {
            int capacity = Math.max(256, this.shadowRoots.length * 2);
            this.shadowRoots = Arrays.copyOf(this.shadowRoots, capacity);
        }

        this.shadowRoots[this.shadowRootCount++] = ((long) packedPosition << 32)
                | Integer.toUnsignedLong(latticeIndex);
    }

    static long frameStamp(int frame) {
        return (frame & 0xFFFFFFFFL) << FRAME_SHIFT;
    }

    public VisibilitySnapshot snapshotMainVisibility() {
        return this.snapshot(this.visitState, this.mainSnapshotBuffers);
    }

    public VisibilitySnapshot snapshotShadowVisibility() {
        return this.snapshot(this.shadowVisitState, this.shadowSnapshotBuffers);
    }

    int packXyz(int x, int y, int z) {
        return ((x - this.baseX) << (2 * XYZ_SHIFT))
                | ((y - this.baseY) << XYZ_SHIFT)
                | (z - this.baseZ);
    }

    int indexOf(int x, int y, int z) {
        int localX = x - this.baseX;
        int localY = y - this.baseY;
        int localZ = z - this.baseZ;

        if (localX < 1 || localX > this.dimX - 2
                || localY < 1 || localY > this.dimY - 2
                || localZ < 1 || localZ > this.dimZ - 2) {
            return -1;
        }

        return (localX * this.dimZ + localZ) * this.dimY + localY;
    }

    private VisibilitySnapshot snapshot(long[] source, SnapshotBuffers buffers) {
        if (source == null) {
            return VisibilitySnapshot.EMPTY;
        }

        int[] visibleFrames = buffers.acquire(source.length);

        for (int index = 0; index < source.length; index++) {
            visibleFrames[index] = (int) (source[index] >>> FRAME_SHIFT);
        }

        return new VisibilitySnapshot(visibleFrames, this.baseX, this.baseY, this.baseZ,
                this.dimX, this.dimY, this.dimZ);
    }

    private void allocate(int dimension) {
        long slots = (long) dimension * dimension * this.dimY;

        if (dimension > MAX_DIMENSION || slots >= MAX_SLOTS) {
            throw new IllegalStateException("Section lattice window exceeds supported render distance");
        }

        this.dimX = dimension;
        this.dimZ = dimension;
        this.strideZ = this.dimY;
        this.strideX = this.dimY * this.dimZ;

        for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
            this.delta[direction] = GraphDirection.x(direction) * this.strideX
                    + GraphDirection.z(direction) * this.strideZ
                    + GraphDirection.y(direction);
        }

        int slotCount = (int) slots;
        this.visitState = new long[slotCount];
        this.shadowVisitState = this.hasShadowPass ? new long[slotCount] : null;
        this.sectionMeta = new long[slotCount];
        this.regionOfCell = new int[slotCount];
        this.latticeSection = new RenderSection[slotCount];
        this.established = false;
    }

    private void rebase(int baseX, int baseZ) {
        Arrays.fill(this.visitState, SENTINEL);

        if (this.shadowVisitState != null) {
            Arrays.fill(this.shadowVisitState, SENTINEL);
        }

        Arrays.fill(this.sectionMeta, VisibilityEncoding.NULL);
        Arrays.fill(this.regionOfCell, -1);
        Arrays.fill(this.latticeSection, null);

        this.baseX = baseX;
        this.baseZ = baseZ;
        this.installedCount = 0;

        for (RenderSection section : this.sections.values()) {
            this.install(section);
        }
    }

    private void shiftRebase(int newBaseX, int newBaseZ) {
        int deltaX = newBaseX - this.baseX;
        int deltaZ = newBaseZ - this.baseZ;
        int interiorXMax = this.dimX - 2;
        int interiorZMax = this.dimZ - 2;

        int xMin = Math.max(1, 1 - deltaX);
        int xMax = Math.min(interiorXMax, interiorXMax - deltaX);
        int zMin = Math.max(1, 1 - deltaZ);
        int zMax = Math.min(interiorZMax, interiorZMax - deltaZ);

        if (xMin > xMax || zMin > zMax) {
            this.rebase(newBaseX, newBaseZ);
            return;
        }

        this.dropLeaving(xMin + deltaX, xMax + deltaX, zMin + deltaZ, zMax + deltaZ);

        if (deltaZ == 0) {
            this.shiftContentsXOnly(deltaX, xMin, xMax);
        } else {
            this.shiftContents(deltaX, deltaZ, xMin, xMax, zMin, zMax);
        }

        this.baseX = newBaseX;
        this.baseZ = newBaseZ;
        this.fillNewBand(xMin, xMax, zMin, zMax);
    }

    private void shiftContentsXOnly(int deltaX, int xMin, int xMax) {
        int destinationOffset = xMin * this.strideX;
        int sourceOffset = (xMin + deltaX) * this.strideX;
        int length = (xMax - xMin + 1) * this.strideX;

        System.arraycopy(this.visitState, sourceOffset, this.visitState, destinationOffset, length);

        if (this.shadowVisitState != null) {
            System.arraycopy(this.shadowVisitState, sourceOffset, this.shadowVisitState, destinationOffset, length);
        }

        System.arraycopy(this.sectionMeta, sourceOffset, this.sectionMeta, destinationOffset, length);
        System.arraycopy(this.regionOfCell, sourceOffset, this.regionOfCell, destinationOffset, length);
        System.arraycopy(this.latticeSection, sourceOffset, this.latticeSection, destinationOffset, length);
    }

    private void shiftContents(int deltaX, int deltaZ, int xMin, int xMax, int zMin, int zMax) {
        int runLength = (zMax - zMin + 1) * this.strideZ;
        int first = deltaX < 0 ? xMax : xMin;
        int last = deltaX < 0 ? xMin : xMax;
        int step = deltaX < 0 ? -1 : 1;

        for (int localX = first; localX != last + step; localX += step) {
            int destinationOffset = localX * this.strideX + zMin * this.strideZ;
            int sourceOffset = (localX + deltaX) * this.strideX + (zMin + deltaZ) * this.strideZ;

            System.arraycopy(this.visitState, sourceOffset, this.visitState, destinationOffset, runLength);

            if (this.shadowVisitState != null) {
                System.arraycopy(this.shadowVisitState, sourceOffset, this.shadowVisitState, destinationOffset, runLength);
            }

            System.arraycopy(this.sectionMeta, sourceOffset, this.sectionMeta, destinationOffset, runLength);
            System.arraycopy(this.regionOfCell, sourceOffset, this.regionOfCell, destinationOffset, runLength);
            System.arraycopy(this.latticeSection, sourceOffset, this.latticeSection, destinationOffset, runLength);
        }
    }

    private void dropLeaving(int sourceXMin, int sourceXMax, int sourceZMin, int sourceZMax) {
        int interiorXMax = this.dimX - 2;
        int interiorZMax = this.dimZ - 2;
        int interiorYMax = this.dimY - 2;

        int xBandMin = sourceXMin == 1 ? sourceXMax + 1 : 1;
        int xBandMax = sourceXMin == 1 ? interiorXMax : sourceXMin - 1;
        int zBandMin = sourceZMin == 1 ? sourceZMax + 1 : 1;
        int zBandMax = sourceZMin == 1 ? interiorZMax : sourceZMin - 1;

        this.dropLeavingRectangle(xBandMin, xBandMax, 1, interiorZMax, interiorYMax);
        this.dropLeavingRectangle(sourceXMin, sourceXMax, zBandMin, zBandMax, interiorYMax);
    }

    private void dropLeavingRectangle(int xMin, int xMax, int zMin, int zMax, int interiorYMax) {
        for (int localX = xMin; localX <= xMax; localX++) {
            for (int localZ = zMin; localZ <= zMax; localZ++) {
                int column = localX * this.strideX + localZ * this.strideZ;

                for (int localY = 1; localY <= interiorYMax; localY++) {
                    if (this.latticeSection[column + localY] != null) {
                        this.installedCount--;
                    }
                }
            }
        }
    }

    private void fillNewBand(int retainedXMin, int retainedXMax, int retainedZMin, int retainedZMax) {
        int interiorXMax = this.dimX - 2;
        int interiorZMax = this.dimZ - 2;
        int interiorYMax = this.dimY - 2;

        int xBandMin = retainedXMin == 1 ? retainedXMax + 1 : 1;
        int xBandMax = retainedXMin == 1 ? interiorXMax : retainedXMin - 1;
        int zBandMin = retainedZMin == 1 ? retainedZMax + 1 : 1;
        int zBandMax = retainedZMin == 1 ? interiorZMax : retainedZMin - 1;

        this.fillBandRectangle(xBandMin, xBandMax, 1, interiorZMax, interiorYMax);
        this.fillBandRectangle(retainedXMin, retainedXMax, zBandMin, zBandMax, interiorYMax);
    }

    private void fillBandRectangle(int xMin, int xMax, int zMin, int zMax, int interiorYMax) {
        for (int localX = xMin; localX <= xMax; localX++) {
            int worldX = this.baseX + localX;

            for (int localZ = zMin; localZ <= zMax; localZ++) {
                int worldZ = this.baseZ + localZ;
                int column = localX * this.strideX + localZ * this.strideZ;

                for (int localY = 1; localY <= interiorYMax; localY++) {
                    int index = column + localY;

                    this.visitState[index] = SENTINEL;

                    if (this.shadowVisitState != null) {
                        this.shadowVisitState[index] = SENTINEL;
                    }

                    this.sectionMeta[index] = VisibilityEncoding.NULL;
                    this.regionOfCell[index] = -1;
                    this.latticeSection[index] = null;

                    RenderSection section = this.sections.get(
                            PositionUtil.packSection(worldX, this.baseY + localY, worldZ));

                    if (section != null) {
                        this.install(section);
                    }
                }
            }
        }
    }

    private void install(RenderSection section) {
        if (this.latticeSection == null) {
            return;
        }

        int index = this.indexOf(section.getChunkX(), section.getChunkY(), section.getChunkZ());

        if (index < 0) {
            return;
        }

        this.visitState[index] = INITIAL;

        if (this.shadowVisitState != null) {
            this.shadowVisitState[index] = INITIAL;
        }

        this.sectionMeta[index] = section.getPackedMetadata();
        this.regionOfCell[index] = section.getRegion().getId();
        this.latticeSection[index] = section;
        this.installedCount++;
    }

    private void uninstall(RenderSection section) {
        int index = this.installedIndex(section.getChunkX(), section.getChunkY(), section.getChunkZ());

        if (index < 0) {
            return;
        }

        this.visitState[index] = SENTINEL;

        if (this.shadowVisitState != null) {
            this.shadowVisitState[index] = SENTINEL;
        }

        this.sectionMeta[index] = VisibilityEncoding.NULL;
        this.regionOfCell[index] = -1;
        this.latticeSection[index] = null;
        this.installedCount--;
    }

    private int installedIndex(int x, int y, int z) {
        if (this.latticeSection == null) {
            return -1;
        }

        int index = this.indexOf(x, y, z);
        return index >= 0 && this.latticeSection[index] != null ? index : -1;
    }
}
