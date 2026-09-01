// SPDX-License-Identifier: LGPL-3.0-only

package org.embeddedt.embeddium.impl.render.chunk.occlusion;

import it.unimi.dsi.fastutil.longs.LongSet;
import org.embeddedt.embeddium.impl.common.util.MathUtil;
import org.embeddedt.embeddium.impl.render.chunk.PackedSectionMetadata;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Vector3ic;

import java.util.Arrays;
import java.util.Objects;

public final class LatticeOcclusionCuller {
    private static final float CHUNK_SECTION_SIZE = 9.125f;

    private final SectionLattice lattice;
    private final int minSectionY;
    private final int maxSectionY;
    private final RegionCullCache regionCullCache = new RegionCullCache();

    private long[] queue = new long[256];
    private int readIndex;
    private int writeIndex;

    public LatticeOcclusionCuller(SectionLattice lattice, int minSectionY, int maxSectionY) {
        this.lattice = lattice;
        this.minSectionY = minSectionY;
        this.maxSectionY = maxSectionY;
    }

    public SectionLattice.VisibilitySnapshot findVisible(Visitor visitor,
                                                         Viewport viewport,
                                                         float searchDistance,
                                                         boolean useOcclusionCulling,
                                                         int cameraSectionDirections,
                                                         LongSet cameraOcclusionSections,
                                                         int frame) {
        this.readIndex = 0;
        this.writeIndex = 0;
        this.lattice.clearShadowRoots();
        this.regionCullCache.begin(viewport, searchDistance);

        boolean cameraInUnloadedSection = this.initialize(visitor, viewport, searchDistance,
                useOcclusionCulling, cameraSectionDirections, frame);

        if (cameraInUnloadedSection) {
            useOcclusionCulling = false;
        }

        while (this.readIndex < this.writeIndex) {
            long entry = this.queue[this.readIndex++];
            int packedPosition = (int) (entry >>> 32);
            int latticeIndex = (int) entry;
            RenderSection section = this.lattice.latticeSection[latticeIndex];

            if (section == null) {
                continue;
            }

            int regionClassification = this.regionCullCache.classify(section.getRegion());
            boolean visible = regionClassification != RegionCullCache.OUTSIDE
                    && (regionClassification == RegionCullCache.DISTANCE_INSIDE
                        || isWithinRenderDistance(viewport.getTransform(), section, searchDistance))
                    && isWithinFrustum(viewport, section)
                    && (cameraOcclusionSections == null || cameraOcclusionSections.contains(section.positionAsLong()));

            visitor.visit(section, visible);

            if (!visible) {
                continue;
            }

            this.lattice.recordShadowRoot(latticeIndex, packedPosition);

            int outgoing;

            if (useOcclusionCulling) {
                long visibilityData = PackedSectionMetadata.getVisibilityData(this.lattice.sectionMeta[latticeIndex]);
                int incoming = (int) (this.lattice.visitState[latticeIndex] & SectionLattice.DIR_MASK);
                outgoing = VisibilityEncoding.getConnections(visibilityData, incoming);
            } else {
                outgoing = GraphDirectionSet.ALL;
            }

            outgoing &= getOutwardDirections(viewport.getChunkCoord(), section);
            this.visitNeighbors(latticeIndex, packedPosition, outgoing, frame);
        }

        return this.lattice.snapshotMainVisibility();
    }

    private boolean initialize(Visitor visitor,
                               Viewport viewport,
                               float searchDistance,
                               boolean useOcclusionCulling,
                               int cameraSectionDirections,
                               int frame) {
        Vector3ic origin = viewport.getChunkCoord();

        if (origin.y() < this.minSectionY) {
            this.initializeOutsideWorld(viewport, searchDistance, frame, this.minSectionY,
                    GraphDirectionSet.of(GraphDirection.DOWN));
            return false;
        }

        if (origin.y() >= this.maxSectionY) {
            this.initializeOutsideWorld(viewport, searchDistance, frame, this.maxSectionY - 1,
                    GraphDirectionSet.of(GraphDirection.UP));
            return false;
        }

        RenderSection section = this.lattice.getRenderSection(origin.x(), origin.y(), origin.z());

        if (section == null) {
            this.initializeOutsideWorld(viewport, searchDistance, frame, origin.y(),
                    GraphDirectionSet.of(GraphDirection.UP) | GraphDirectionSet.of(GraphDirection.DOWN));
            return true;
        }

        int latticeIndex = this.lattice.indexOf(origin.x(), origin.y(), origin.z());
        Objects.checkIndex(latticeIndex, this.lattice.latticeSection.length);

        long frameStamp = SectionLattice.frameStamp(frame);
        this.lattice.visitState[latticeIndex] = frameStamp;
        visitor.visit(section, true);
        this.lattice.recordShadowRoot(latticeIndex,
                this.lattice.packXyz(origin.x(), origin.y(), origin.z()));

        int outgoing;

        if (useOcclusionCulling) {
            outgoing = cameraSectionDirections >= 0
                    ? cameraSectionDirections
                    : VisibilityEncoding.getConnections(
                            PackedSectionMetadata.getVisibilityData(this.lattice.sectionMeta[latticeIndex]));
        } else {
            outgoing = GraphDirectionSet.ALL;
        }

        this.visitNeighbors(latticeIndex, this.lattice.packXyz(origin.x(), origin.y(), origin.z()), outgoing, frame);
        return false;
    }

    private void initializeOutsideWorld(Viewport viewport,
                                        float searchDistance,
                                        int frame,
                                        int height,
                                        int incomingDirection) {
        Vector3ic origin = viewport.getChunkCoord();
        int radius = MathUtil.mojfloor(searchDistance / 16.0f);

        this.tryVisit(origin.x(), height, origin.z(), incomingDirection, frame, viewport);

        for (int layer = 1; layer <= radius; layer++) {
            for (int z = -layer; z < layer; z++) {
                int x = Math.abs(z) - layer;
                this.tryVisit(origin.x() + x, height, origin.z() + z, incomingDirection, frame, viewport);
            }

            for (int z = layer; z > -layer; z--) {
                int x = layer - Math.abs(z);
                this.tryVisit(origin.x() + x, height, origin.z() + z, incomingDirection, frame, viewport);
            }
        }

        for (int layer = radius + 1; layer <= 2 * radius; layer++) {
            int edge = layer - radius;

            for (int z = -radius; z <= -edge; z++) {
                int x = -z - layer;
                this.tryVisit(origin.x() + x, height, origin.z() + z, incomingDirection, frame, viewport);
            }

            for (int z = edge; z <= radius; z++) {
                int x = z - layer;
                this.tryVisit(origin.x() + x, height, origin.z() + z, incomingDirection, frame, viewport);
            }

            for (int z = radius; z >= edge; z--) {
                int x = layer - z;
                this.tryVisit(origin.x() + x, height, origin.z() + z, incomingDirection, frame, viewport);
            }

            for (int z = -edge; z >= -radius; z--) {
                int x = layer + z;
                this.tryVisit(origin.x() + x, height, origin.z() + z, incomingDirection, frame, viewport);
            }
        }
    }

    private void tryVisit(int x, int y, int z, int incomingDirection, int frame, Viewport viewport) {
        int latticeIndex = this.lattice.indexOf(x, y, z);

        if (latticeIndex < 0) {
            return;
        }

        RenderSection section = this.lattice.latticeSection[latticeIndex];

        if (section == null || !isWithinFrustum(viewport, section)) {
            return;
        }

        this.visitNode(latticeIndex, this.lattice.packXyz(x, y, z), incomingDirection, frame);
    }

    private void visitNeighbors(int latticeIndex, int packedPosition, int outgoing, int frame) {
        for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
            if (!GraphDirectionSet.contains(outgoing, direction)) {
                continue;
            }

            int neighborIndex = latticeIndex + this.lattice.delta[direction];

            if (this.lattice.latticeSection[neighborIndex] == null) {
                continue;
            }

            this.visitNode(neighborIndex,
                    packedPosition + SectionLattice.XYZ_STEP[direction],
                    GraphDirectionSet.of(GraphDirection.opposite(direction)),
                    frame);
        }
    }

    private void visitNode(int latticeIndex, int packedPosition, int incomingDirection, int frame) {
        long frameStamp = SectionLattice.frameStamp(frame);
        long state = this.lattice.visitState[latticeIndex];

        if ((state >>> SectionLattice.FRAME_SHIFT) != (frameStamp >>> SectionLattice.FRAME_SHIFT)) {
            state = frameStamp;
            this.enqueue(latticeIndex, packedPosition);
        }

        this.lattice.visitState[latticeIndex] = state | incomingDirection;
    }

    private void enqueue(int latticeIndex, int packedPosition) {
        if (this.writeIndex >= this.queue.length) {
            this.queue = Arrays.copyOf(this.queue, this.queue.length * 2);
        }

        this.queue[this.writeIndex++] = ((long) packedPosition << 32) | Integer.toUnsignedLong(latticeIndex);
    }

    private static int getOutwardDirections(Vector3ic origin, RenderSection section) {
        int directions = 0;

        directions |= section.getChunkX() <= origin.x() ? GraphDirectionSet.of(GraphDirection.WEST) : 0;
        directions |= section.getChunkX() >= origin.x() ? GraphDirectionSet.of(GraphDirection.EAST) : 0;
        directions |= section.getChunkY() <= origin.y() ? GraphDirectionSet.of(GraphDirection.DOWN) : 0;
        directions |= section.getChunkY() >= origin.y() ? GraphDirectionSet.of(GraphDirection.UP) : 0;
        directions |= section.getChunkZ() <= origin.z() ? GraphDirectionSet.of(GraphDirection.NORTH) : 0;
        directions |= section.getChunkZ() >= origin.z() ? GraphDirectionSet.of(GraphDirection.SOUTH) : 0;

        return directions;
    }

    static boolean isWithinRenderDistance(CameraTransform camera, RenderSection section, float maximumDistance) {
        int originX = section.getOriginX() - camera.intX;
        int originY = section.getOriginY() - camera.intY;
        int originZ = section.getOriginZ() - camera.intZ;

        float deltaX = nearestToZero(originX, originX + 16) - camera.fracX;
        float deltaY = nearestToZero(originY, originY + 16) - camera.fracY;
        float deltaZ = nearestToZero(originZ, originZ + 16) - camera.fracZ;

        return deltaX * deltaX + deltaZ * deltaZ < maximumDistance * maximumDistance
                && Math.abs(deltaY) < maximumDistance;
    }

    private static int nearestToZero(int minimum, int maximum) {
        int clamped = 0;

        if (minimum > 0) {
            clamped = minimum;
        }

        if (maximum < 0) {
            clamped = maximum;
        }

        return clamped;
    }

    static boolean isWithinFrustum(Viewport viewport, RenderSection section) {
        return viewport.isBoxVisible(section.getCenterX(), section.getCenterY(), section.getCenterZ(),
                CHUNK_SECTION_SIZE);
    }

    public interface Visitor {
        void visit(RenderSection section, boolean visible);
    }
}
