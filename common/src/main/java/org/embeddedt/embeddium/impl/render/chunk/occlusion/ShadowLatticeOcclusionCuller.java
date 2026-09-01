// SPDX-License-Identifier: LGPL-3.0-only

package org.embeddedt.embeddium.impl.render.chunk.occlusion;

import org.embeddedt.embeddium.impl.render.chunk.PackedSectionMetadata;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;

import java.util.Arrays;

public final class ShadowLatticeOcclusionCuller {
    private static final float AXIS_EPSILON = 1.0E-4f;
    private static final byte QUEUED = 1;
    private static final byte ROOT = 1 << 1;
    private static final byte REPORTED = 1 << 2;

    private final SectionLattice lattice;
    private final RegionCullCache regionCullCache = new RegionCullCache();

    private long[] queue = new long[256];
    private int[] searchStamp = new int[0];
    private byte[] incomingDirections = new byte[0];
    private byte[] expandedDirections = new byte[0];
    private byte[] flags = new byte[0];
    private int searchEpoch;

    public ShadowLatticeOcclusionCuller(SectionLattice lattice) {
        this.lattice = lattice;
    }

    public SectionLattice.VisibilitySnapshot findVisible(LatticeOcclusionCuller.Visitor visitor,
                                                          Viewport viewport,
                                                          float searchDistance,
                                                          float lightX,
                                                          float lightY,
                                                          float lightZ,
                                                          int frame) {
        this.beginSearch(viewport, searchDistance);

        int towardLight = towardLightDirections(lightX, lightY, lightZ);
        int readIndex = 0;
        int writeIndex = this.seedRoots();
        long frameStamp = SectionLattice.frameStamp(frame);

        while (readIndex < writeIndex) {
            long entry = this.queue[readIndex++];
            int packedPosition = (int) (entry >>> 32);
            int latticeIndex = (int) entry;
            RenderSection section = this.lattice.latticeSection[latticeIndex];

            if (section == null) {
                continue;
            }

            this.flags[latticeIndex] &= ~QUEUED;

            if ((this.flags[latticeIndex] & REPORTED) == 0) {
                int regionClassification = this.regionCullCache.classify(section.getRegion());
                boolean visible = regionClassification != RegionCullCache.OUTSIDE
                        && (regionClassification == RegionCullCache.DISTANCE_INSIDE
                            || LatticeOcclusionCuller.isWithinRenderDistance(
                                    viewport.getTransform(), section, searchDistance))
                        && LatticeOcclusionCuller.isWithinFrustum(viewport, section);

                if (visible) {
                    this.lattice.shadowVisitState[latticeIndex] = frameStamp;
                    visitor.visit(section, true);
                }

                this.flags[latticeIndex] |= REPORTED;
            }

            int outgoingDirections;

            if ((this.flags[latticeIndex] & ROOT) != 0) {
                outgoingDirections = GraphDirectionSet.ALL;
            } else {
                long metadata = this.lattice.sectionMeta[latticeIndex];
                long visibilityData = PackedSectionMetadata.isBuilt(metadata)
                        ? PackedSectionMetadata.getVisibilityData(metadata)
                        : VisibilityEncoding.EVERYTHING;
                outgoingDirections = VisibilityEncoding.getConnections(
                        visibilityData, this.incomingDirections[latticeIndex] & GraphDirectionSet.ALL);
            }

            outgoingDirections &= towardLight;
            outgoingDirections &= ~(this.expandedDirections[latticeIndex] & GraphDirectionSet.ALL);
            this.expandedDirections[latticeIndex] |= (byte) outgoingDirections;

            for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
                if (!GraphDirectionSet.contains(outgoingDirections, direction)) {
                    continue;
                }

                int neighborIndex = latticeIndex + this.lattice.delta[direction];

                if (this.lattice.latticeSection[neighborIndex] == null) {
                    continue;
                }

                writeIndex = this.visitNeighbor(writeIndex, neighborIndex,
                        packedPosition + SectionLattice.XYZ_STEP[direction],
                        GraphDirection.opposite(direction));
            }
        }

        return this.lattice.snapshotShadowVisibility();
    }

    private void beginSearch(Viewport viewport, float searchDistance) {
        if (this.searchStamp.length != this.lattice.latticeSection.length) {
            int length = this.lattice.latticeSection.length;
            this.searchStamp = new int[length];
            this.incomingDirections = new byte[length];
            this.expandedDirections = new byte[length];
            this.flags = new byte[length];
            this.searchEpoch = 1;
        } else if (this.searchEpoch == Integer.MAX_VALUE) {
            Arrays.fill(this.searchStamp, 0);
            this.searchEpoch = 1;
        } else {
            this.searchEpoch++;
        }

        this.regionCullCache.begin(viewport, searchDistance);
    }

    private int seedRoots() {
        int writeIndex = 0;

        for (int index = 0; index < this.lattice.shadowRootCount; index++) {
            long entry = this.lattice.shadowRoots[index];
            int latticeIndex = (int) entry;

            if (this.searchStamp[latticeIndex] == this.searchEpoch) {
                this.flags[latticeIndex] |= ROOT;
                continue;
            }

            this.initializeCell(latticeIndex);
            this.flags[latticeIndex] = ROOT | QUEUED;
            this.ensureQueueCapacity(writeIndex);
            this.queue[writeIndex++] = entry;
        }

        return writeIndex;
    }

    private int visitNeighbor(int writeIndex, int latticeIndex, int packedPosition, int incomingDirection) {
        int incoming = GraphDirectionSet.of(incomingDirection);

        if (this.searchStamp[latticeIndex] != this.searchEpoch) {
            this.initializeCell(latticeIndex);
            this.incomingDirections[latticeIndex] = (byte) incoming;
            this.flags[latticeIndex] = QUEUED;
        } else {
            if ((this.incomingDirections[latticeIndex] & incoming) != 0) {
                return writeIndex;
            }

            this.incomingDirections[latticeIndex] |= (byte) incoming;

            if ((this.flags[latticeIndex] & (ROOT | QUEUED)) != 0) {
                return writeIndex;
            }

            this.flags[latticeIndex] |= QUEUED;
        }

        this.ensureQueueCapacity(writeIndex);
        this.queue[writeIndex++] = ((long) packedPosition << 32) | Integer.toUnsignedLong(latticeIndex);
        return writeIndex;
    }

    private void initializeCell(int latticeIndex) {
        this.searchStamp[latticeIndex] = this.searchEpoch;
        this.incomingDirections[latticeIndex] = 0;
        this.expandedDirections[latticeIndex] = 0;
        this.flags[latticeIndex] = 0;
    }

    private void ensureQueueCapacity(int writeIndex) {
        if (writeIndex >= this.queue.length) {
            this.queue = Arrays.copyOf(this.queue, this.queue.length * 2);
        }
    }

    private static int towardLightDirections(float lightX, float lightY, float lightZ) {
        if (!Float.isFinite(lightX) || !Float.isFinite(lightY) || !Float.isFinite(lightZ)) {
            return GraphDirectionSet.ALL;
        }

        int directions = GraphDirectionSet.NONE;

        if (lightX <= AXIS_EPSILON) {
            directions |= GraphDirectionSet.of(GraphDirection.WEST);
        }
        if (lightX >= -AXIS_EPSILON) {
            directions |= GraphDirectionSet.of(GraphDirection.EAST);
        }
        if (lightY <= AXIS_EPSILON) {
            directions |= GraphDirectionSet.of(GraphDirection.DOWN);
        }
        if (lightY >= -AXIS_EPSILON) {
            directions |= GraphDirectionSet.of(GraphDirection.UP);
        }
        if (lightZ <= AXIS_EPSILON) {
            directions |= GraphDirectionSet.of(GraphDirection.NORTH);
        }
        if (lightZ >= -AXIS_EPSILON) {
            directions |= GraphDirectionSet.of(GraphDirection.SOUTH);
        }

        return directions;
    }
}
