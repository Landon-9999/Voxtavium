package org.embeddedt.embeddium.impl.render.chunk.lists;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import lombok.AccessLevel;
import lombok.Getter;
import org.embeddedt.embeddium.impl.render.chunk.ChunkUpdateType;
import org.embeddedt.embeddium.impl.render.chunk.PackedSectionMetadata;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import java.util.EnumMap;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.OcclusionCuller;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.SectionLattice;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;

public class VisibleChunkCollector implements OcclusionCuller.Visitor {
    @Getter(AccessLevel.PACKAGE)
    private final ObjectArrayList<ChunkRenderList> sortedRenderLists;
    private final EnumMap<ChunkUpdateType, ChunkRebuildQueue> sortedRebuildLists;
    private final int[] rebuildQueueOverflowCounts;
    private final ChunkRenderList[] renderListsByRegion;

    private final int frame;

    private final int targetQueueSize;
    private final double cameraX;
    private final double cameraY;
    private final double cameraZ;

    private final SectionLattice lattice;

    private boolean hasAdditionalUpdates;

    @Getter
    private int visibleSectionCount;

    public VisibleChunkCollector(SectionLattice lattice, int frame, int regionIdsLength, int targetQueueSize,
                                 double cameraX, double cameraY, double cameraZ) {
        this.lattice = lattice;
        this.frame = frame;

        this.sortedRenderLists = new ObjectArrayList<>();
        this.sortedRebuildLists = new EnumMap<>(ChunkUpdateType.class);
        this.rebuildQueueOverflowCounts = new int[ChunkUpdateType.VALUES.length];
        this.targetQueueSize = targetQueueSize;
        this.cameraX = cameraX;
        this.cameraY = cameraY;
        this.cameraZ = cameraZ;
        this.renderListsByRegion = new ChunkRenderList[regionIdsLength];

        for (var type : ChunkUpdateType.VALUES) {
            this.sortedRebuildLists.put(type, new ChunkRebuildQueue(cameraX, cameraY, cameraZ,
                    type == ChunkUpdateType.INITIAL_BUILD));
        }
    }

    private ChunkRenderList createRenderList(RenderRegion region) {
        ChunkRenderList renderList = new ChunkRenderList(region);
        this.sortedRenderLists.add(renderList);
        this.renderListsByRegion[region.getId()] = renderList;
        return renderList;
    }

    @Override
    public void visit(int latticeIndex, int regionId, int sectionIndex, int meta, boolean visible) {
        // Note: even if a section does not have render objects, we must ensure the render list is initialized and put
        // into the sorted queue of lists, so that we maintain the correct order of draw calls.
        ChunkRenderList renderList = this.renderListsByRegion[regionId];

        if (renderList == null) {
            renderList = this.createRenderList(this.lattice.sectionAt(latticeIndex).getRegion());
        }

        if (visible) {
            this.visibleSectionCount++;
            int visualsFlags = PackedSectionMetadata.getCompactVisualsFlags(meta);
            if (visualsFlags != 0) {
                renderList.add(sectionIndex, visualsFlags);
            }

            ChunkUpdateType type = PackedSectionMetadata.getCompactPendingUpdate(meta);

            // Skip sections with an in-flight build to avoid redundant work. This is an advisory
            // check only: submitRebuildTasks() will validate getPendingUpdate() independently before
            // scheduling, so a stale read here cannot cause a double submission.
            if (type != null && !PackedSectionMetadata.isCompactBuildInFlight(meta)) {
                this.addToRebuildLists(this.lattice.sectionAt(latticeIndex), type);
            }
        }
    }

    void addToRebuildLists(RenderSection section, ChunkUpdateType type) {
        ChunkRebuildQueue queue = this.sortedRebuildLists.get(type);

        if (type == ChunkUpdateType.INITIAL_BUILD) {
            if (queue.size() >= this.targetQueueSize) {
                this.rebuildQueueOverflowCounts[type.ordinal()]++;
                this.hasAdditionalUpdates = true;
            }
            queue.retainNearest(section, this.targetQueueSize);
        } else {
            queue.add(section);
        }
    }

    public SortedRenderLists createRenderLists() {
        return new SortedRenderLists(this.sortedRenderLists);
    }

    public ChunkRebuildLists getRebuildLists() {
        EnumMap<ChunkUpdateType, Integer> overflowCounts = new EnumMap<>(ChunkUpdateType.class);
        if (this.hasAdditionalUpdates) {
            var values = ChunkUpdateType.VALUES;
            for (int i = 0; i < values.length; i++) {
                if (this.rebuildQueueOverflowCounts[i] != 0) {
                    overflowCounts.put(values[i], this.rebuildQueueOverflowCounts[i]);
                }
            }
        }
        var lists = new ChunkRebuildLists(this.sortedRebuildLists, this.hasAdditionalUpdates, overflowCounts);
        lists.prioritize(this.cameraX, this.cameraY, this.cameraZ);
        return lists;
    }
}
