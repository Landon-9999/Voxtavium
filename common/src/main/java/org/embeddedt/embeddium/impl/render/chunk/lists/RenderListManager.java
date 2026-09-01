package org.embeddedt.embeddium.impl.render.chunk.lists;

import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import lombok.Getter;
import lombok.Setter;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.GraphDirection;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.OcclusionCuller;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.OcclusionNode;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.SectionLattice;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding;
import org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadAnalyzer;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

public class RenderListManager {
    private static final AtomicInteger NEXT_TRAVERSAL_ID = new AtomicInteger();

    @Getter
    @NotNull
    private SortedRenderLists renderLists;
    @Getter
    @NotNull
    private ChunkRebuildLists rebuildLists;

    @Nullable
    private final OcclusionCuller occlusionCuller;
    @Nullable
    private final SectionGraph sectionGraph;
    private final boolean useLatticeTraversal;
    private final boolean shadowLatticeTraversal;
    private final boolean useAsyncGraphSearch;

    private final Long2ReferenceMap<OcclusionNode> occlusionNodes = new Long2ReferenceOpenHashMap<>();

    private CompletableFuture<VisibleChunkCollector> currentOcclusionFuture;

    @Getter
    @Setter
    private boolean needsUpdate = true;

    @Getter
    private int lastUpdatedFrame;

    private int pendingLastUpdatedFrame;
    private int lastLegacyTraversalId = -1;
    private int lastLatticeTraversalId = -1;
    private int pendingTraversalId = -1;

    @NotNull
    private SectionLattice.VisibilitySnapshot visibilitySnapshot = SectionLattice.VisibilitySnapshot.EMPTY;
    @Nullable
    private SectionLattice.VisibilitySnapshot pendingVisibilitySnapshot;

    private final ArrayDeque<Runnable> updateTasks = new ArrayDeque<>();

    private final ExecutorService asyncGraphExecutor;

    @Nullable
    private final SectionTicker sectionTicker;

    public static final class RenderListDebugStatistics {
        private final Object2IntOpenHashMap<TerrainRenderPass> renderPassCounts;
        private final int[] sortingSectionCounts;

        public RenderListDebugStatistics(Object2IntOpenHashMap<TerrainRenderPass> renderPassCounts, int[] sortingSectionCounts) {
            this.renderPassCounts = renderPassCounts;
            this.sortingSectionCounts = sortingSectionCounts;
        }

        public Object2IntOpenHashMap<TerrainRenderPass> renderPassCounts() {
            return this.renderPassCounts;
        }

        public int[] sortingSectionCounts() {
            return this.sortingSectionCounts;
        }

        public String getSortingString() {
            StringBuilder sb = new StringBuilder();

            sb.append("Sorting: ");
            TranslucentQuadAnalyzer.Level[] values = TranslucentQuadAnalyzer.Level.VALUES;
            for (int i = 0; i < values.length; i++) {
                TranslucentQuadAnalyzer.Level level = values[i];
                sb.append(level.name());
                sb.append('=');
                sb.append(sortingSectionCounts[level.ordinal()]);
                if((i + 1) < values.length) {
                    sb.append(", ");
                }
            }

            return sb.toString();
        }
    }

    private RenderListDebugStatistics debugStatistics;

    public RenderListManager(int minSectionY, int maxSectionY, boolean useAsyncGraphSearch, @Nullable SectionTicker sectionTicker) {
        this(minSectionY, maxSectionY, useAsyncGraphSearch, sectionTicker, null, false, false);
    }

    public RenderListManager(int minSectionY, int maxSectionY, boolean useAsyncGraphSearch,
                             @Nullable SectionTicker sectionTicker, @Nullable SectionGraph sectionGraph,
                             boolean useLatticeTraversal) {
        this(minSectionY, maxSectionY, useAsyncGraphSearch, sectionTicker, sectionGraph,
                useLatticeTraversal, false);
    }

    public RenderListManager(int minSectionY, int maxSectionY, boolean useAsyncGraphSearch,
                             @Nullable SectionTicker sectionTicker, @Nullable SectionGraph sectionGraph,
                             boolean useLatticeTraversal, boolean shadowLatticeTraversal) {
        this.sectionTicker = sectionTicker;
        this.sectionGraph = sectionGraph;
        this.useLatticeTraversal = useLatticeTraversal;
        this.shadowLatticeTraversal = shadowLatticeTraversal;
        this.useAsyncGraphSearch = useAsyncGraphSearch;

        if (useLatticeTraversal && sectionGraph == null) {
            throw new IllegalArgumentException("Lattice traversal requires a section graph");
        }
        if (shadowLatticeTraversal && !useLatticeTraversal) {
            throw new IllegalArgumentException("Shadow lattice traversal requires lattice traversal");
        }

        if (useAsyncGraphSearch && !useLatticeTraversal) {
            this.asyncGraphExecutor = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable);
                thread.setName("Celeritas chunk graph search thread");
                thread.setDaemon(true);
                return thread;
            });
        } else {
            this.asyncGraphExecutor = null;
        }
        this.occlusionCuller = useLatticeTraversal
                ? null
                : new OcclusionCuller(this.occlusionNodes, minSectionY, maxSectionY);
        this.renderLists = SortedRenderLists.empty();
        this.rebuildLists = ChunkRebuildLists.EMPTY;
    }

    public void startGraphUpdate(Viewport viewport, int frame, float searchDistance, boolean useOcclusionCulling, int cameraSectionDirections, LongSet cameraOcclusionSections, boolean allowInfiniteUpdateTasks) {
        if (this.currentOcclusionFuture != null) {
            throw new IllegalStateException("Occlusion work in progress while trying to submit next task");
        }
        if (this.shadowLatticeTraversal) {
            throw new IllegalStateException("Shadow lattice traversal requires a light vector");
        }

        var visitor = new VisibleChunkCollector(frame, allowInfiniteUpdateTasks);
        int traversalId = NEXT_TRAVERSAL_ID.getAndIncrement();

        Supplier<VisibleChunkCollector> occlusionTask = () -> {
            if (this.useLatticeTraversal) {
                this.pendingVisibilitySnapshot = Objects.requireNonNull(this.sectionGraph).findVisible(
                        visitor::visit, viewport, searchDistance, useOcclusionCulling,
                        cameraSectionDirections, cameraOcclusionSections, traversalId);
            } else {
                Objects.requireNonNull(this.occlusionCuller).findVisible(visitor, viewport, searchDistance, useOcclusionCulling,
                        cameraSectionDirections, cameraOcclusionSections, traversalId);
            }

            if (this.sectionTicker != null) {
                this.sectionTicker.onRenderListUpdated(visitor.getSortedRenderLists());
            }

            return visitor;
        };

        this.submitGraphUpdate(occlusionTask, frame, traversalId);
    }

    public void startShadowGraphUpdate(Viewport viewport,
                                       int frame,
                                       float searchDistance,
                                       float lightX,
                                       float lightY,
                                       float lightZ,
                                       boolean allowInfiniteUpdateTasks) {
        if (this.currentOcclusionFuture != null) {
            throw new IllegalStateException("Occlusion work in progress while trying to submit next task");
        }
        if (!this.shadowLatticeTraversal) {
            throw new IllegalStateException("Shadow lattice traversal is not enabled");
        }

        var visitor = new VisibleChunkCollector(frame, allowInfiniteUpdateTasks);
        int traversalId = NEXT_TRAVERSAL_ID.getAndIncrement();

        Supplier<VisibleChunkCollector> occlusionTask = () -> {
            this.pendingVisibilitySnapshot = Objects.requireNonNull(this.sectionGraph).findShadowVisible(
                    visitor::visit, viewport, searchDistance, lightX, lightY, lightZ, traversalId);

            if (this.sectionTicker != null) {
                this.sectionTicker.onRenderListUpdated(visitor.getSortedRenderLists());
            }

            return visitor;
        };

        this.submitGraphUpdate(occlusionTask, frame, traversalId);
    }

    private void submitGraphUpdate(Supplier<VisibleChunkCollector> occlusionTask,
                                   int frame,
                                   int traversalId) {
        this.pendingLastUpdatedFrame = frame;
        this.pendingTraversalId = traversalId;
        this.needsUpdate = false;

        try {
            if (this.useLatticeTraversal) {
                this.currentOcclusionFuture = Objects.requireNonNull(this.sectionGraph)
                        .submitSearch(occlusionTask, this.useAsyncGraphSearch);
                if (!this.useAsyncGraphSearch) {
                    this.finishPreviousGraphUpdate();
                }
            } else if (this.asyncGraphExecutor != null) {
                this.currentOcclusionFuture = CompletableFuture.supplyAsync(occlusionTask, this.asyncGraphExecutor);
            } else {
                this.currentOcclusionFuture = CompletableFuture.completedFuture(occlusionTask.get());
                this.finishPreviousGraphUpdate();
            }
        } catch (RuntimeException exception) {
            this.needsUpdate = true;
            throw exception;
        }
    }

    public void finishPreviousGraphUpdate() {
        if (currentOcclusionFuture != null) {
            try {
                VisibleChunkCollector visitor = currentOcclusionFuture.join();

                this.renderLists = visitor.createRenderLists();
                this.rebuildLists = visitor.getRebuildLists();

                if (this.useLatticeTraversal) {
                    this.visibilitySnapshot = Objects.requireNonNull(this.pendingVisibilitySnapshot);
                    this.lastLatticeTraversalId = this.pendingTraversalId;
                    this.pendingVisibilitySnapshot = null;
                } else {
                    this.lastLegacyTraversalId = this.pendingTraversalId;
                }

                this.lastUpdatedFrame = this.pendingLastUpdatedFrame;
                this.debugStatistics = null;
            } finally {
                this.currentOcclusionFuture = null;

                if (this.useLatticeTraversal) {
                    Objects.requireNonNull(this.sectionGraph).finishSearch();
                }
            }
        }

        Runnable task;

        while ((task = updateTasks.poll()) != null) {
            task.run();
        }
    }

    public void destroy() {
        if (currentOcclusionFuture != null) {
            this.finishPreviousGraphUpdate();
        }

        if (asyncGraphExecutor != null) {
            asyncGraphExecutor.shutdown();

            try {
                if (!asyncGraphExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                    throw new InterruptedException();
                }
            } catch (InterruptedException e) {
                throw new IllegalStateException("Async graph executor has somehow not shut down");
            }
        }
    }

    private OcclusionNode getOcclusionNode(int x, int y, int z) {
        return this.occlusionNodes.get(PositionUtil.packSection(x, y, z));
    }

    public long getVisibilityData(int x, int y, int z) {
        if (this.useLatticeTraversal) {
            return Objects.requireNonNull(this.sectionGraph).getVisibilityData(x, y, z);
        }

        OcclusionNode node = this.getOcclusionNode(x, y, z);
        return node == null ? VisibilityEncoding.NULL : node.getVisibilityData();
    }

    private void connectNeighborNodes(OcclusionNode render) {
        for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
            OcclusionNode adj = this.getOcclusionNode(render.getChunkX() + GraphDirection.x(direction),
                    render.getChunkY() + GraphDirection.y(direction),
                    render.getChunkZ() + GraphDirection.z(direction));

            if (adj != null) {
                adj.setAdjacentNode(GraphDirection.opposite(direction), render);
                render.setAdjacentNode(direction, adj);
            }
        }
    }

    private void disconnectNeighborNodes(OcclusionNode render) {
        for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
            OcclusionNode adj = render.getAdjacent(direction);

            if (adj != null) {
                adj.setAdjacentNode(GraphDirection.opposite(direction), null);
                render.setAdjacentNode(direction, null);
            }
        }
    }

    private void assertOcclusionNotRunning() {
        if (this.currentOcclusionFuture != null) {
            throw new IllegalStateException("Attempted to update occlusion graph during occlusion!");
        }
    }

    public void attachRenderSection(RenderSection section) {
        this.assertOcclusionNotRunning();

        if (this.useLatticeTraversal) {
            this.needsUpdate = true;
            return;
        }

        var key = section.positionAsLong();

        OcclusionNode occlusionNode = this.occlusionNodes.get(key);

        if (occlusionNode != null) {
            throw new IllegalStateException("Occlusion node already exists for section " + section);
        }

        var node = new OcclusionNode(section);
        this.occlusionNodes.put(key, node);
        this.connectNeighborNodes(node);
        this.needsUpdate = true;
    }

    public void detachRenderSection(RenderSection section) {
        this.assertOcclusionNotRunning();

        if (this.useLatticeTraversal) {
            this.needsUpdate = true;
            return;
        }

        var key = section.positionAsLong();

        OcclusionNode occlusionNode = this.occlusionNodes.remove(key);

        if (occlusionNode == null) {
            throw new IllegalStateException("Occlusion node does not exist for section " + section);
        }

        this.disconnectNeighborNodes(occlusionNode);
        this.needsUpdate = true;
    }

    private void submitUpdateTask(Runnable runnable) {
        if (this.currentOcclusionFuture == null) {
            runnable.run();
        } else {
            this.updateTasks.add(runnable);
        }
    }

    public void updateVisibilityData(int x, int y, int z, long visibilityData) {
        if (this.useLatticeTraversal) {
            return;
        }

        this.submitUpdateTask(() -> {
            var node = this.getOcclusionNode(x, y, z);
            if (node != null) {
                node.setVisibilityData(visibilityData);
                this.needsUpdate = true;
            }
        });
    }

    public boolean isSectionVisible(int x, int y, int z) {
        if (this.useLatticeTraversal) {
            return this.visibilitySnapshot.isSectionVisible(x, y, z, this.lastLatticeTraversalId);
        }

        OcclusionNode render = this.getOcclusionNode(x, y, z);

        if (render == null) {
            return false;
        }

        return render.getLastVisibleFrame() >= this.lastLegacyTraversalId;
    }

    public void tickVisibleRenders() {
        if (this.sectionTicker != null) {
            this.sectionTicker.tickVisibleRenders();
        }
    }


    public RenderListDebugStatistics getDebugStatistics() {
        if (this.debugStatistics == null) {
            this.debugStatistics = computeDebugStatistics();
        }
        return this.debugStatistics;
    }

    private RenderListDebugStatistics computeDebugStatistics() {
        Object2IntOpenHashMap<TerrainRenderPass> renderPassCounts = new Object2IntOpenHashMap<>();

        var iterator = renderLists.iterator();

        int[] sectionCounts = new int[TranslucentQuadAnalyzer.Level.VALUES.length];

        boolean isSorting = renderLists.getPasses().stream().anyMatch(TerrainRenderPass::isSorted);

        while (iterator.hasNext()) {
            var renderList = iterator.next();

            if (renderList.getSectionsWithGeometryCount() == 0) {
                continue;
            }

            var region = renderList.getRegion();

            for (TerrainRenderPass pass : region.getPasses()) {
                int numToAdd = 0;
                var storage = region.getStorage(pass);
                var iter = Objects.requireNonNull(renderList.sectionsWithGeometryIterator(false));

                while (iter.hasNext()) {
                    int sectionIndex = iter.nextByteAsInt();
                    var pMeshData = storage.getDataPointer(sectionIndex);

                    if (storage.getSliceMask(pMeshData) != 0) {
                        numToAdd++;
                    }
                }

                if (numToAdd > 0) {
                    renderPassCounts.addTo(pass, numToAdd);
                }
            }

            if (isSorting) {
                var iter = Objects.requireNonNull(renderList.sectionsWithGeometryIterator(false));

                while (iter.hasNext()) {
                    int sectionIndex = iter.nextByteAsInt();
                    var section = region.getSection(sectionIndex);

                    // Do not count sections without translucent data
                    if(section == null || section.getTranslucencySortStates().isEmpty()) {
                        continue;
                    }

                    sectionCounts[section.getHighestSortingLevel().ordinal()]++;
                }
            }
        }

        return new RenderListDebugStatistics(renderPassCounts, sectionCounts);
    }
}
