package org.embeddedt.embeddium.impl.render.chunk;

import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.*;
import lombok.Getter;
import org.embeddedt.embeddium.impl.common.util.TimeUtil;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.profiling.TimerQueryManager;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildContext;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkTaskOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkUploadQueue;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkBuilder;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobMetricsTracker;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobResult;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobCollector;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderSortTask;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderTask;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltSectionMeshParts;
import org.embeddedt.embeddium.impl.render.chunk.data.MinecraftBuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.fog.FogService;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList;
import org.embeddedt.embeddium.impl.render.chunk.lists.RenderListManager;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionGraph;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionTicker;
import org.embeddedt.embeddium.impl.render.chunk.lists.SortedRenderLists;
import org.embeddedt.embeddium.impl.render.chunk.metrics.RenderSectionMetricsTracker;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegionManager;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderFogComponent;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.common.util.MathUtil;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.render.viewport.frustum.ShadowSearchFrustum;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.embeddedt.embeddium.impl.util.iterator.ByteIterator;
import org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadAnalyzer;
import org.embeddedt.embeddium.impl.util.suppliers.ExpiringSupplier;
import org.embeddedt.embeddium.impl.util.task.CancellationToken;
import org.jetbrains.annotations.MustBeInvokedByOverriders;
import org.jetbrains.annotations.Nullable;
import org.joml.*;

import java.lang.Math;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public abstract class RenderSectionManager {
    /**
     * When true, the section manager will continuously mark all sections as needing to be remeshed whenever the
     * update queue empties.
     */
    protected static final boolean CONTINUOUSLY_REMESH_WORLD = false;

    private final ChunkBuilder builder;

    private final Thread renderThread = Thread.currentThread();

    private final RenderRegionManager regions;

    private final Long2ReferenceMap<RenderSection> sectionByPosition = new Long2ReferenceOpenHashMap<>();

    private final ConcurrentLinkedDeque<ChunkJobResult<? extends ChunkTaskOutput>> buildResults = new ConcurrentLinkedDeque<>();
    private final ConcurrentLinkedDeque<ChunkJobResult<? extends ChunkTaskOutput>> blockingResults = new ConcurrentLinkedDeque<>();
    private final ChunkUploadQueue pendingUploads = new ChunkUploadQueue();
    private final ChunkUpdateBudget updateBudget = new ChunkUpdateBudget();
    private static final ChunkUpdateType[] DEFERRED_TYPES = {
            ChunkUpdateType.REBUILD, ChunkUpdateType.INITIAL_BUILD, ChunkUpdateType.SORT
    };
    private int nextDeferredType;
    private boolean uploadImmediately;
    private final ConcurrentLinkedDeque<Runnable> asyncSubmittedTasks = new ConcurrentLinkedDeque<>();

    private final ChunkRenderer chunkRenderer;

    private final int renderDistance;

    protected @Nullable Vector3ic lastCameraPosition;
    protected Vector3d cameraPosition = new Vector3d();

    @Getter
    private final RenderPassConfiguration<?> renderPassConfiguration;

    private final Set<TerrainRenderPass> disabledRenderPasses;

    private final int minSection, maxSection;

    // Lattice and search thread shared by the terrain and shadow passes.
    private final SectionGraph sectionGraph;

    protected final RenderListManager renderListManager;

    @Nullable
    protected final RenderListManager shadowRenderListManager;

    // Set by the shadow pass, which precedes the terrain pass in a frame and submits both searches. The terrain
    // pass of the same frame then skips re-running the search.
    private boolean shadowPassRanThisFrame;

    // Shared by every section (one allocation, not one per section); installed on each RenderSection so its
    // packedMetadata changes fan out to the list manager mirror(s).
    private final RenderSection.MetadataSink metadataSink = this::pushSectionMetadata;

    protected final ReferenceSet<RenderSection> sectionsWithGlobalEntities = new ReferenceOpenHashSet<>();

    private final Object2ObjectOpenHashMap<TerrainRenderPass, TimerQueryManager> renderPassDrawTimers = new Object2ObjectOpenHashMap<>();

    protected final ReferenceSet<RenderSection> sectionsRequestingUpdate = new ReferenceOpenHashSet<>();

    @Getter
    protected final ChunkJobMetricsTracker jobMetricsTracker = new ChunkJobMetricsTracker();

    @Getter
    protected final RenderSectionMetricsTracker sectionMetricsTracker = new RenderSectionMetricsTracker();

    @Deprecated
    public RenderSectionManager(RenderPassConfiguration<?> configuration, Supplier<ChunkBuildContext> contextSupplier,
                                BiFunction<RenderDevice, RenderPassConfiguration<?>, ChunkRenderer> chunkRenderer,
                                int renderDistance, CommandList commandList, int minSection, int maxSection,
                                int requestedThreads) {
        this(configuration, contextSupplier, chunkRenderer, renderDistance, commandList, minSection, maxSection, requestedThreads, false);
    }

    public RenderSectionManager(RenderPassConfiguration<?> configuration, Supplier<ChunkBuildContext> contextSupplier,
                                BiFunction<RenderDevice, RenderPassConfiguration<?>, ChunkRenderer> chunkRenderer,
                                int renderDistance, CommandList commandList, int minSection, int maxSection,
                                int requestedThreads, boolean hasShadowPass) {
        this(configuration, contextSupplier, chunkRenderer, renderDistance, commandList, minSection, maxSection,
                requestedThreads, hasShadowPass, true);
    }

    public RenderSectionManager(RenderPassConfiguration<?> configuration, Supplier<ChunkBuildContext> contextSupplier,
                                BiFunction<RenderDevice, RenderPassConfiguration<?>, ChunkRenderer> chunkRenderer,
                                int renderDistance, CommandList commandList, int minSection, int maxSection,
                                int requestedThreads, boolean hasShadowPass, boolean useOptimizedTraversal) {
        this.chunkRenderer = chunkRenderer.apply(RenderDevice.INSTANCE, configuration);

        this.renderPassConfiguration = configuration;

        this.builder = new ChunkBuilder(this::managedBlock, contextSupplier, requestedThreads);

        this.renderDistance = renderDistance;

        this.regions = new RenderRegionManager(commandList, this.renderPassConfiguration);

        this.minSection = minSection;
        this.maxSection = maxSection;
        AsyncOcclusionMode asyncMode = this.getAsyncOcclusionMode();
        this.sectionGraph = new SectionGraph(this.minSection, this.maxSection, asyncMode, hasShadowPass);
        this.renderListManager = new RenderListManager(this.sectionGraph, false, asyncMode,
                useOptimizedTraversal, this.createSectionTicker());
        if (hasShadowPass) {
            this.shadowRenderListManager = new RenderListManager(this.sectionGraph, true, asyncMode,
                    this.useOptimizedShadowTraversal(useOptimizedTraversal), this.createSectionTicker());
        } else {
            this.shadowRenderListManager = null;
        }

        this.disabledRenderPasses = new ReferenceArraySet<>();
    }

    protected abstract AsyncOcclusionMode getAsyncOcclusionMode();

    protected boolean useOptimizedShadowTraversal(boolean useOptimizedTraversal) {
        return useOptimizedTraversal;
    }

    protected @Nullable SectionTicker createSectionTicker() {
        return null;
    }

    public void managedBlock(BooleanSupplier isDone) {
        while (!isDone.getAsBoolean()) {
            Runnable task = this.asyncSubmittedTasks.poll();
            if (task != null) {
                task.run();
            } else {
                LockSupport.parkNanos("Wait", 100000L);
            }
        }
    }

    public void runAsyncTasks() {
        Runnable task;

        while ((task = this.asyncSubmittedTasks.poll()) != null) {
            task.run();
        }

        this.renderPassDrawTimers.values().forEach(TimerQueryManager::updateTime);
    }

    /**
     * Whether terrain is being rendered for shadows.
     */
    public boolean isInShadowPass() {
        return false;
    }

    protected boolean isShadowPassBeforeTerrain() {
        return true;
    }

    protected boolean isDebugInfoShown() {
        return false;
    }

    /**
     * Terrain-pass update: run the terrain search (unless the shadow pass already ran it this frame) and the
     * per-frame camera bookkeeping.
     */
    public void update(Viewport positionedViewport, boolean spectator) {
        this.updateCameraPosition(positionedViewport);

        if (this.shadowPassRanThisFrame) {
            // The shadow pass searched for this frame if the graph was dirty then. Any needsUpdate raised by
            // build results between the two passes carries over to the next frame.
            this.shadowPassRanThisFrame = false;
        } else {
            this.createTerrainRenderList(positionedViewport, null, spectator);
        }

        this.checkTranslucencyChange();
    }

    public void updateForShadowPass(Viewport playerViewport, Viewport shadowViewport, boolean spectator) {
        if (this.shadowRenderListManager == null) {
            throw new IllegalStateException("No shadow pass configured");
        }

        this.updateCameraPosition(playerViewport);
        boolean shadowFirst = this.isShadowPassBeforeTerrain();
        this.shadowPassRanThisFrame = shadowFirst;

        if (shadowFirst && this.renderListManager.isNeedsUpdate()) {
            this.createTerrainRenderList(playerViewport, null, spectator);
        }

        float searchDistance = this.getSearchDistance(null);
        if (shadowFirst) {
            this.finishTerrainGraphUpdate();
        } else {
            this.renderListManager.finishIfWindowChanges(shadowViewport, searchDistance);
        }

        Vector3fc lightVector = null;

        if (this.shouldUseShadowOcclusionCulling(playerViewport, spectator)
                && shadowViewport.getFrustum() instanceof ShadowSearchFrustum searchFrustum
                && searchFrustum.supportsOcclusionSearch()) {
            lightVector = new Vector3f(searchFrustum.shadowLightX(), searchFrustum.shadowLightY(), searchFrustum.shadowLightZ());
        }

        this.shadowRenderListManager.startShadowGraphUpdate(shadowViewport, this.regions.getRegionIdsLength(),
                searchDistance, lightVector, this.getTargetQueueSize());
    }

    protected boolean shouldUseShadowOcclusionCulling(Viewport playerViewport, boolean spectator) {
        return this.shouldUseOcclusionCulling(playerViewport, spectator);
    }

    public void updateCameraPosition(Viewport positionedViewport) {
        this.lastCameraPosition = positionedViewport.getBlockCoord();
        var transform = positionedViewport.getTransform();
        this.cameraPosition.set(transform.x, transform.y, transform.z);
    }

    public boolean hasShadowPass() {
        return this.shadowRenderListManager != null;
    }

    /**
     * Whether the shadow pass has already run this frame, in which case the terrain pass must not join the
     * searches it submitted.
     */
    public boolean didShadowPassRunThisFrame() {
        return this.shadowPassRanThisFrame;
    }

    private void checkTranslucencyChange() {
        if(lastCameraPosition == null)
            return;

        int camSectionX = PositionUtil.posToSectionCoord(cameraPosition.x);
        int camSectionY = PositionUtil.posToSectionCoord(cameraPosition.y);
        int camSectionZ = PositionUtil.posToSectionCoord(cameraPosition.z);

        this.scheduleTranslucencyUpdates(camSectionX, camSectionY, camSectionZ);
    }

    private void scheduleTranslucencyUpdates(int camSectionX, int camSectionY, int camSectionZ) {
        var renderListManager = this.getCurrentRenderListManager();
        var allowImportant = allowImportantRebuilds();
        var translucentPass = this.renderPassConfiguration.defaultTranslucentMaterial().pass;
        if (!this.hasTranslucencySortedSections()) {
            return;
        }
        for (Iterator<ChunkRenderList> it = renderListManager.getRenderLists().iterator(); it.hasNext(); ) {
            ChunkRenderList entry = it.next();
            var region = entry.getRegion();
            if (!region.hasSectionsInPass(translucentPass)) {
                continue;
            }
            ByteIterator sectionIterator = entry.sectionsWithGeometryIterator();
            if (sectionIterator == null) {
                continue;
            }
            while (sectionIterator.hasNext()) {
                var section = region.getSection(sectionIterator.nextByteAsInt());

                if (section == null || !section.isNeedsDynamicTranslucencySorting()) {
                    // Sections without sortable translucent data are not relevant
                    continue;
                }

                ChunkUpdateType update = ChunkUpdateType.getPromotionUpdateType(section.getPendingUpdate(), (allowImportant && this.shouldPrioritizeRebuild(section)) ? ChunkUpdateType.IMPORTANT_SORT : ChunkUpdateType.SORT);

                if (update == null) {
                    // We wouldn't be able to resort this section anyway
                    continue;
                }

                double dx = cameraPosition.x - section.lastCameraX;
                double dy = cameraPosition.y - section.lastCameraY;
                double dz = cameraPosition.z - section.lastCameraZ;
                double camDelta = (dx * dx) + (dy * dy) + (dz * dz);

                if (camDelta < 1) {
                    // Didn't move enough, ignore
                    continue;
                }

                boolean cameraChangedSection = camSectionX != PositionUtil.posToSectionCoord(section.lastCameraX) ||
                        camSectionY != PositionUtil.posToSectionCoord(section.lastCameraY) ||
                        camSectionZ != PositionUtil.posToSectionCoord(section.lastCameraZ);

                if (cameraChangedSection || section.isAlignedWithSectionOnGrid(camSectionX, camSectionY, camSectionZ)) {
                    section.setPendingUpdate(update);
                    renderListManager.enqueueInterimUpdate(section, update);

                    section.lastCameraX = cameraPosition.x;
                    section.lastCameraY = cameraPosition.y;
                    section.lastCameraZ = cameraPosition.z;
                }
            }
        }
    }

    /**
     * {@return true if the renderer should respect per-frame queue limits and not try to update as many chunks as
     * possible per frame}
     */
    protected boolean shouldRespectUpdateTaskQueueSizeLimit() {
        return true;
    }

    private void createTerrainRenderList(Viewport viewport, Matrix4fc projectionMatrix, boolean spectator) {
        final var searchDistance = this.getSearchDistance(projectionMatrix);
        final var useOcclusionCulling = this.shouldUseOcclusionCulling(viewport, spectator);
        final var cameraSectionDirections = useOcclusionCulling ? this.getCameraSectionDirections(viewport) : -1;
        final var cameraOcclusionSections = useOcclusionCulling ? this.getCameraOcclusionSections(viewport) : null;

        this.renderListManager.startGraphUpdate(viewport, this.regions.getRegionIdsLength(),
                searchDistance, useOcclusionCulling, cameraSectionDirections, cameraOcclusionSections,
                this.getTargetQueueSize());
    }

    protected int getCameraSectionDirections(Viewport viewport) {
        return -1;
    }

    protected @Nullable LongSet getCameraOcclusionSections(Viewport viewport) {
        return null;
    }

    private int getTargetQueueSize() {
        if (this.shouldRespectUpdateTaskQueueSizeLimit()) {
            return (int) Math.min(Integer.MAX_VALUE, (long) this.builder.getTargetQueueSize() * 10);
        } else {
            return Integer.MAX_VALUE;
        }
    }

    protected abstract boolean useFogOcclusion();

    private float getSearchDistance(@Nullable Matrix4fc projectionMatrix) {
        float distance;

        if (this.useFogOcclusion()) {
            distance = this.getEffectiveRenderDistance(projectionMatrix);
        } else {
            distance = this.getRenderDistance();
        }

        return distance;
    }

    protected abstract boolean shouldUseOcclusionCulling(Viewport viewport, boolean spectator);

    private boolean hasTranslucencySortedSections() {
        return this.getCurrentRenderListManager().getRenderLists().getPasses().stream().anyMatch(TerrainRenderPass::isSorted);
    }

    protected abstract boolean isSectionVisuallyEmpty(int x, int y, int z);

    public void onSectionAdded(int x, int y, int z) {
        long key = PositionUtil.packSection(x, y, z);

        if (this.sectionByPosition.containsKey(key)) {
            return;
        }

        RenderRegion region = this.regions.createForChunk(x, y, z);

        RenderSection renderSection = new RenderSection(region, x, y, z);
        region.addSection(renderSection);
        renderSection.setMetadataSink(this.metadataSink);

        this.sectionByPosition.put(key, renderSection);

        this.sectionGraph.attachRenderSection(renderSection);
        this.markGraphDirty();

        this.invalidateCachedSectionData(renderSection);

        if (this.isSectionVisuallyEmpty(x, y, z)) {
            this.updateSectionInfo(renderSection, RenderSection.EMPTY_DATA);
        } else {
            renderSection.setPendingUpdate(ChunkUpdateType.INITIAL_BUILD);
        }


        this.markGraphDirty();
    }

    public void onSectionRemoved(int x, int y, int z) {
        RenderSection section = this.sectionByPosition.remove(PositionUtil.packSection(x, y, z));

        if (section == null) {
            return;
        }

        RenderRegion region = section.getRegion();

        if (region != null) {
            region.removeSection(section);
        }

        this.invalidateCachedSectionData(section);

        this.updateSectionInfo(section, null);

        this.sectionGraph.detachRenderSection(section);
        this.markGraphDirty();

        this.sectionMetricsTracker.removeSection(section);

        section.delete();

        this.markGraphDirty();
    }

    public void renderLayer(ChunkRenderMatrices matrices, TerrainRenderPass pass, CameraTransform occlusionCamera, CameraTransform camera) {
        if (disabledRenderPasses.contains(pass)) {
            return;
        }

        RenderDevice device = RenderDevice.INSTANCE;
        CommandList commandList = device.createCommandList();

        boolean shouldProfile = isDebugInfoShown();

        TimerQueryManager timer = null;

        if (shouldProfile) {
            timer = renderPassDrawTimers.computeIfAbsent(pass, $ -> new TimerQueryManager());
            timer.startProfiling();
        }

        try {
            this.chunkRenderer.render(matrices, commandList, this.getCurrentRenderListManager().getRenderLists(), pass, occlusionCamera, camera);
        } finally {
            if (shouldProfile) {
                timer.finishProfiling();
            }
        }

        commandList.flush();
    }

    public boolean isSectionVisible(int x, int y, int z) {
        return this.getCurrentRenderListManager().isSectionVisible(x, y, z);
    }

    private boolean rebuildListHasUpdates() {
        for (var queue : this.getCurrentRenderListManager().getRebuildLists().byUpdateType().values()) {
            if (!queue.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Inject sections that requested a rebuild between graph updates into the appropriate rebuild lists.
     */
    private void promoteInterimRebuildList() {
        if (this.sectionsRequestingUpdate.isEmpty()) {
            return;
        }

        var rebuildLists = this.getCurrentRenderListManager().getRebuildLists().byUpdateType();
        boolean graphUpdatePending = this.getCurrentRenderListManager().isNeedsUpdate();

        for (var section : this.sectionsRequestingUpdate) {
            var updateType = section.getPendingUpdate();
            if (updateType == null) {
                // should never happen, but be defensive
                continue;
            }
            if (!graphUpdatePending || updateType.isImportant()) {
                rebuildLists.get(updateType).add(section);
            }
        }

        this.sectionsRequestingUpdate.clear();
    }

    public void updateChunks(boolean updateImmediately) {
        if (this.isInShadowPass()) return;
        this.updateBudget.beginFrame(System.nanoTime());
        this.regions.update();
        this.jobMetricsTracker.tick();
        this.collectChunkBuildResults();
        int ready = this.pendingUploads.ordinarySize();
        this.builder.tickSchedulingBudget(ready - this.updateBudget.uploadLimit(ready));
        this.promoteInterimRebuildList();
        this.renderListManager.getRebuildLists().prioritize(this.cameraPosition.x, this.cameraPosition.y, this.cameraPosition.z);
        if (this.shadowRenderListManager != null) {
            this.shadowRenderListManager.getRebuildLists().prioritize(this.cameraPosition.x, this.cameraPosition.y, this.cameraPosition.z);
        }
        this.uploadImmediately = updateImmediately;

        if (!this.rebuildListHasUpdates()
                && (this.shadowRenderListManager == null || this.shadowRenderListManager.getRebuildLists().isEmpty())) {
            this.builder.setDispatchBudgetLimited(false);
            if (CONTINUOUSLY_REMESH_WORLD && !this.renderListManager.getRebuildLists().hasAdditionalUpdates()) {
                this.scheduleRebuildAll();
            }
            return;
        }

        var blockingRebuilds = new ChunkJobCollector(Integer.MAX_VALUE, this.blockingResults::add);
        var deferredRebuilds = updateImmediately ? blockingRebuilds
                : new ChunkJobCollector(this.builder.getSchedulingBudget(), this.buildResults::add);
        this.submitRebuildTasks(blockingRebuilds, true, ChunkUpdateType.IMPORTANT_REBUILD);
        this.submitRebuildTasks(blockingRebuilds, true, ChunkUpdateType.IMPORTANT_SORT);
        boolean budgetLimited = this.submitRebuildTasks(deferredRebuilds, updateImmediately, null);
        budgetLimited |= this.renderListManager.getRebuildLists().hasAdditionalUpdates();
        if (this.shadowRenderListManager != null) {
            budgetLimited |= this.shadowRenderListManager.getRebuildLists().hasAdditionalUpdates();
        }
        this.builder.setDispatchBudgetLimited(budgetLimited);
        blockingRebuilds.awaitCompletion(this.builder);
        this.builder.tick();
    }

    public void uploadChunks() {
        this.collectChunkBuildResults();
        int pending = this.pendingUploads.size();
        if (pending == 0) return;
        long start = System.nanoTime();
        int ordinary = this.pendingUploads.ordinarySize();
        var results = this.pendingUploads.take(this.uploadImmediately ? ordinary : this.updateBudget.uploadLimit(ordinary),
                this.cameraPosition.x, this.cameraPosition.y, this.cameraPosition.z);
        if (results.isEmpty()) return;
        try {
            this.finishAllGraphUpdates();
            this.processChunkBuildResults(results);
        } finally {
            this.updateBudget.recordUpload(System.nanoTime() - start, results.size());
            this.pendingUploads.releaseBatch();
        }
        if (this.renderListManager.getRebuildLists().hasAdditionalUpdates()
                || this.shadowRenderListManager != null && this.shadowRenderListManager.getRebuildLists().hasAdditionalUpdates()) {
            this.markGraphDirty();
        }
    }

    public final void tickVisibleRenders() {
        this.getCurrentRenderListManager().tickVisibleRenders();
    }

    private void processChunkBuildResults(ArrayList<ChunkJobResult.Success<? extends ChunkTaskOutput>> results) {
        this.regions.uploadMeshes(RenderDevice.INSTANCE.createCommandList(), results, this::markGraphDirty);

        for (var holder : results) {
            var result = holder.output();
            if (result instanceof ChunkBuildOutput buildResult) {
                result.render.setLastFullBuildFrame(result.buildTime);
                boolean changed = this.updateSectionInfo(result.render, buildResult.info);

                if (changed) {
                    // The chunk graph must be rebuilt if the render section reports the info has changed. This
                    // could indicate an occlusion data update, block entity addition/removal, animated texture
                    // change, etc.
                    this.markGraphDirty();
                }

                // We only change the translucency info on full rebuilds, as sorts can keep using the same data
                this.updateTranslucencyInfo(result.render, buildResult.meshes);
            }

            if (result.render.onBuildFinished(result.buildTime)) this.markGraphDirty();

            result.render.setLastBuiltFrame(result.buildTime);
            this.sectionMetricsTracker.updateSectionBuildDuration(result.render, holder.executionTimeNanos());
        }
    }

    private void updateTranslucencyInfo(RenderSection render, Map<TerrainRenderPass, BuiltSectionMeshParts> meshes) {
        Map<TerrainRenderPass, TranslucentQuadAnalyzer.SortState> sortStates = new Reference2ObjectArrayMap<>();
        for(var entry : meshes.entrySet()) {
            if(entry.getKey().isSorted()) {
                sortStates.put(entry.getKey(), Objects.requireNonNull(entry.getValue().sortState()).compactForStorage());
            }
        }
        render.setTranslucencySortStates(sortStates.isEmpty() ? Collections.emptyMap() : sortStates);
    }

    // Section MetadataSink: mirrors a section's packed metadata into the graph-search lattice on every
    // packedMetadata mutation (visibility/visuals via setInfo, pending update, build-in-flight).
    private void pushSectionMetadata(RenderSection section) {
        this.sectionGraph.updateSectionMetadata(section.getChunkX(), section.getChunkY(), section.getChunkZ(),
                section.getPackedMetadata(), this::markGraphDirty);
    }

    @MustBeInvokedByOverriders
    protected boolean updateSectionInfo(RenderSection render, @Nullable BuiltRenderSectionData info) {
        boolean changed = render.setInfo(info);

        if (changed) {
            if (!(info instanceof MinecraftBuiltRenderSectionData<?, ?> data)) {
                this.sectionsWithGlobalEntities.remove(render);
            } else if (!data.globalBlockEntities.isEmpty()) {
                this.sectionsWithGlobalEntities.add(render);
            }
        }

        return changed;
    }


    private void collectChunkBuildResults() {
        var failure = this.drainResults(this.blockingResults, null);
        failure = this.drainResults(this.buildResults, failure);
        if (failure != null) {
            this.pendingUploads.clear();
            throw failure;
        }
    }

    private @Nullable RuntimeException drainResults(Queue<ChunkJobResult<? extends ChunkTaskOutput>> results,
                                                     @Nullable RuntimeException firstFailure) {
        ChunkJobResult<? extends ChunkTaskOutput> result;
        while ((result = results.poll()) != null) {
            if (result instanceof ChunkJobResult.Success<? extends ChunkTaskOutput> successfulResult) {
                this.jobMetricsTracker.collectMetrics(successfulResult);
                if (results == this.blockingResults) this.pendingUploads.addUrgent(successfulResult);
                else this.pendingUploads.add(successfulResult);
                if (successfulResult.executionTimeNanos() >= 0) this.builder.releaseJob();
            } else if (result instanceof ChunkJobResult.Failure<? extends ChunkTaskOutput> failure) {
                if (firstFailure == null) {
                    firstFailure = failure.asException();
                } else if (firstFailure != failure.throwable()) {
                    firstFailure.addSuppressed(failure.throwable());
                }
            } else {
                throw new AssertionError();
            }
        }
        return firstFailure;
    }

    private int getPendingUploadCount() {
        return this.blockingResults.size() + this.buildResults.size() + this.pendingUploads.size();
    }

    private ChunkUpdateType nextDeferredUpdate(boolean reserveSlot) {
        if (reserveSlot) {
            for (int i = 0; i < DEFERRED_TYPES.length; i++) {
                var type = DEFERRED_TYPES[this.nextDeferredType];
                this.nextDeferredType = (this.nextDeferredType + 1) % DEFERRED_TYPES.length;
                if (this.nextRebuildQueue(type) != null) return type;
            }
            return null;
        }

        var rebuilds = this.nextRebuildQueue(ChunkUpdateType.REBUILD);
        var initial = this.nextRebuildQueue(ChunkUpdateType.INITIAL_BUILD);
        if (initial != null && (rebuilds == null || this.compareSectionDistance(initial.peek(), rebuilds.peek()) < 0)) {
            return ChunkUpdateType.INITIAL_BUILD;
        }
        if (rebuilds != null) return ChunkUpdateType.REBUILD;
        return this.nextRebuildQueue(ChunkUpdateType.SORT) != null ? ChunkUpdateType.SORT : null;
    }

    private boolean submitRebuildTasks(ChunkJobCollector collector, boolean immediate, @Nullable ChunkUpdateType urgent) {
        boolean reserveSlot = !immediate;
        while (collector.canOffer() && (immediate || this.updateBudget.canPrepare())) {
            var type = urgent != null ? urgent : this.nextDeferredUpdate(reserveSlot);
            if (type == null) return false;
            var queue = this.nextRebuildQueue(type);
            if (queue == null) return false;
            RenderSection section = queue.remove();
            if (section.isDisposed() || section.getPendingUpdate() != type) {
                continue;
            }
            CancellationToken previous = section.getBuildCancellationToken();
            if (previous != null && !type.isImportant()) continue;
            int buildSequence = section.getLastSubmittedFrame() + 1;
            long start = System.nanoTime();
            ChunkBuilderTask<? extends ChunkTaskOutput> task;
            try {
                task = type.isSort() ? this.createSortTask(section, buildSequence) : this.createRebuildTask(section, buildSequence);
            } finally {
                this.updateBudget.recordPreparation(System.nanoTime() - start, immediate);
            }
            if (task == null && type.isSort()) {
                section.setPendingUpdate(null);
                continue;
            }
            if (previous != null) previous.setCancelled();
            CancellationToken token = null;
            if (task != null) {
                var job = this.builder.scheduleTask(task, type.isImportant(), collector::onJobFinished);
                collector.addSubmittedJob(job);
                token = job;
            } else {
                var result = new ChunkJobResult.Success<>(
                        new ChunkBuildOutput(section, RenderSection.EMPTY_DATA, Reference2ReferenceMaps.emptyMap(), buildSequence), -1);
                collector.addImmediateResult(result);
            }
            section.onBuildSubmitted(buildSequence, token, type.isSort());
            reserveSlot = false;
        }
        return urgent == null && this.nextDeferredUpdate(false) != null;
    }

    private Queue<RenderSection> nextRebuildQueue(ChunkUpdateType type) {
        Queue<RenderSection> terrain = this.renderListManager.getRebuildLists().byUpdateType().get(type);
        if (this.shadowRenderListManager == null) return terrain.isEmpty() ? null : terrain;
        Queue<RenderSection> shadow = this.shadowRenderListManager.getRebuildLists().byUpdateType().get(type);
        if (terrain.isEmpty()) return shadow.isEmpty() ? null : shadow;
        if (shadow.isEmpty()) return terrain;
        return this.compareSectionDistance(terrain.peek(), shadow.peek()) <= 0 ? terrain : shadow;
    }

    private int compareSectionDistance(RenderSection left, RenderSection right) {
        int distance = Double.compare(this.squaredDistance(left), this.squaredDistance(right));
        return distance != 0 ? distance : compareSectionPosition(left, right);
    }

    private double squaredDistance(RenderSection section) {
        double x = section.getCenterX() - this.cameraPosition.x;
        double y = section.getCenterY() - this.cameraPosition.y;
        double z = section.getCenterZ() - this.cameraPosition.z;
        return x * x + y * y + z * z;
    }

    private static int compareSectionPosition(RenderSection left, RenderSection right) {
        int x = Integer.compare(left.getChunkX(), right.getChunkX());
        if (x != 0) return x;
        int y = Integer.compare(left.getChunkY(), right.getChunkY());
        return y != 0 ? y : Integer.compare(left.getChunkZ(), right.getChunkZ());
    }

    protected abstract @Nullable ChunkBuilderTask<ChunkBuildOutput> createRebuildTask(RenderSection render, int frame);

    public ChunkBuilderSortTask createSortTask(RenderSection render, int frame) {
        if(!render.isNeedsDynamicTranslucencySorting())
            return null;
        return new ChunkBuilderSortTask(render, (float)cameraPosition.x, (float)cameraPosition.y,
                (float)cameraPosition.z, frame, render.getTranslucencySortStates(),
                this.renderPassConfiguration);
    }

    public void markGraphDirty() {
        this.markShadowGraphDirty();
        this.renderListManager.setNeedsUpdate(true);
    }

    public void markShadowGraphDirty() {
        if (this.shadowRenderListManager != null) {
            this.shadowRenderListManager.setNeedsUpdate(true);
        }
    }

    public void finishTerrainGraphUpdate() {
        this.renderListManager.finishPreviousGraphUpdate();
    }

    public void finishAllGraphUpdates() {
        this.finishTerrainGraphUpdate();
        if (this.shadowRenderListManager != null) {
            this.shadowRenderListManager.finishPreviousGraphUpdate();
        }
    }

    /**
     * Whether {@link #update} must run in the current pass. In the terrain pass this is also true when the shadow
     * pass already ran the terrain search this frame, so that {@link #update} can consume that state.
     */
    public boolean needsUpdate() {
        if (this.isInShadowPass()) {
            return this.shadowRenderListManager.isNeedsUpdate();
        }
        return this.renderListManager.isNeedsUpdate() || this.shadowPassRanThisFrame;
    }

    public ChunkBuilder getBuilder() {
        return this.builder;
    }

    public void destroy() {
        this.finishAllGraphUpdates();

        this.builder.shutdown(); // stop all the workers, and cancel any tasks

        try {
            this.collectChunkBuildResults();
        } finally {
            this.pendingUploads.clear();
            this.renderListManager.destroy();
            if (this.shadowRenderListManager != null) {
                this.shadowRenderListManager.destroy();
            }
            this.sectionGraph.destroy();

            try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
                this.regions.delete(commandList);
                this.chunkRenderer.delete(commandList);
            }

            this.renderPassDrawTimers.values().forEach(TimerQueryManager::close);
            this.renderPassDrawTimers.clear();
            this.sectionsWithGlobalEntities.clear();
        }
    }

    public int getTotalSections() {
        return this.sectionByPosition.size();
    }

    public int getVisibleChunkCount() {
        var sections = 0;
        var iterator = this.getCurrentRenderListManager().getRenderLists().iterator();

        while (iterator.hasNext()) {
            var renderList = iterator.next();
            sections += renderList.getSectionsWithGeometryCount();
        }

        return sections;
    }

    public final void scheduleAsyncTask(Runnable runnable) {
        if (Thread.currentThread() == this.renderThread) {
            // Run immediately, otherwise the thread may deadlock waiting for itself
            runnable.run();
        } else {
            asyncSubmittedTasks.add(runnable);
        }
    }

    private void scheduleRebuildOffThread(int x, int y, int z, boolean important) {
        scheduleAsyncTask(() -> this.scheduleSectionForRebuild(x, y, z, important));
    }

    public final void scheduleRebuild(int x, int y, int z, boolean important) {
        if (Thread.currentThread() != renderThread) {
            this.scheduleRebuildOffThread(x, y, z, important);
            return;
        }

        this.scheduleSectionForRebuild(x, y, z, important);
    }

    protected void invalidateCachedSectionData(RenderSection section) {

    }

    protected void scheduleSectionForRebuild(int x, int y, int z, boolean important) {
        RenderSection section = this.sectionByPosition.get(PositionUtil.packSection(x, y, z));

        if (section != null) {
            this.invalidateCachedSectionData(section);

            ChunkUpdateType pendingUpdate;

            if (allowImportantRebuilds() && (important || this.shouldPrioritizeRebuild(section))) {
                pendingUpdate = ChunkUpdateType.IMPORTANT_REBUILD;
            } else {
                pendingUpdate = ChunkUpdateType.REBUILD;
            }

            if (section.requestUpdate(pendingUpdate)) {
                // Check importance using the section's new update type, as it may not be exactly what we requested
                important = section.getPendingUpdate().isImportant();

                if (important ||
                        (!this.getCurrentRenderListManager().isNeedsUpdate() &&
                            this.sectionsRequestingUpdate.size() < this.builder.getSchedulingBudget())) {
                    this.sectionsRequestingUpdate.add(section);
                } else {
                    this.markGraphDirty();
                }
            }
        }
    }

    public void scheduleRebuildAll() {
        for (var section : this.sectionByPosition.values()) {
            if ((section.isBuilt() && section.getBuiltContext() != RenderSection.EMPTY_DATA)
                    || !this.isSectionVisuallyEmpty(section.getChunkX(), section.getChunkY(), section.getChunkZ())) {
                this.invalidateCachedSectionData(section);
                section.requestUpdate(ChunkUpdateType.REBUILD);
            }
        }
        this.markGraphDirty();
    }

    private static final float NEARBY_REBUILD_DISTANCE = MathUtil.square(16.0f);

    private boolean shouldPrioritizeRebuild(RenderSection section) {
        return this.lastCameraPosition != null && section.getSquaredDistanceFromBlockCenter(this.lastCameraPosition.x(), this.lastCameraPosition.y(), this.lastCameraPosition.z()) < NEARBY_REBUILD_DISTANCE;
    }

    /**
     * {@return true if rebuilds of chunks near the player should block the main thread, reduces flickering but will
     * potentially cause lag spikes}
     */
    protected boolean allowImportantRebuilds() {
        return false;
    }

    private float getEffectiveRenderDistance(@Nullable Matrix4fc projectionMatrix) {
        var color = ChunkShaderFogComponent.FOG_SERVICE.getFogColor();
        var alpha = color[3];
        var distance = ChunkShaderFogComponent.FOG_SERVICE.getFogCutoff();
        var shape = ChunkShaderFogComponent.FOG_SERVICE.getFogShapeIndex();

        var renderDistance = this.getRenderDistance();

        // The fog must be fully opaque in order to skip rendering of chunks behind it
        if (Math.abs(alpha - 1.0f) >= 1.0E-5F) {
            return renderDistance;
        }

        if (shape == FogService.FOG_SHAPE_PLANAR) {
            // The cullers measure the cylindrical distance max(|xz|, |y|) from the camera, which for spherical and
            // cylindrical fog is never larger than the distance the shader fogs by, so the cutoff can be used
            // as-is. Planar fog instead measures depth along the view axis, which is *smaller* than that distance,
            // so the cutoff has to be scaled up to the worst case before the cullers can use it.
            var secant = getMaximumFrustumSecant(projectionMatrix);

            if (secant == 0.0f) {
                // Not a projection we can bound the view cone of; assume fog can hide nothing.
                return renderDistance;
            }

            distance *= secant;
        }

        return Math.min(renderDistance, distance + 0.5f);
    }

    /**
     * Computes the largest factor by which a point inside the view frustum can be farther from the camera than its
     * depth along the view axis.
     *
     * <p>Computing from the projection rather than from the game's setting keeps this correct
     * under dynamic FOV, spyglasses, aspect ratio changes, temporal jitter, and any mod which alters the
     * projection.
     */
    private static float getMaximumFrustumSecant(@Nullable Matrix4fc projectionMatrix) {
        if (projectionMatrix == null) {
            return 0.0f;
        }

        // A perspective projection divides by -z (m23 = -1 before any scaling). An orthographic one (used by the
        // shadow pass) leaves w untouched, has no apex, and therefore no bounded view cone.
        float w = Math.abs(projectionMatrix.m23());

        if (w == 0.0f) {
            return 0.0f;
        }

        float tanX = (w + Math.abs(projectionMatrix.m20())) / Math.abs(projectionMatrix.m00());
        float tanY = (w + Math.abs(projectionMatrix.m21())) / Math.abs(projectionMatrix.m11());

        float secant = (float)Math.sqrt(1.0 + (tanX * tanX) + (tanY * tanY));

        // Rejects a degenerate projection (a zero or NaN term anywhere above lands here) rather than letting it
        // poison the search distance.
        if (!(secant >= 1.0f) || !Float.isFinite(secant)) {
            return 0.0f;
        }

        return secant;
    }

    private float getRenderDistance() {
        return this.renderDistance * 16.0f;
    }

    public RenderSection getRenderSection(int x, int y, int z) {
        return this.sectionByPosition.get(PositionUtil.packSection(x, y, z));
    }

    public Collection<RenderSection> getAllRenderSections() {
        return Collections.unmodifiableCollection(this.sectionByPosition.values());
    }

    private Collection<String> getSortingStrings() {
        List<String> list = new ArrayList<>();

        int[] sectionCounts = new int[TranslucentQuadAnalyzer.Level.VALUES.length];

        for (Iterator<ChunkRenderList> it = this.getCurrentRenderListManager().getRenderLists().iterator(); it.hasNext(); ) {
            var renderList = it.next();
            var region = renderList.getRegion();
            var listIter = renderList.sectionsWithGeometryIterator();
            if(listIter != null) {
                while(listIter.hasNext()) {
                    RenderSection section = region.getSection(listIter.nextByteAsInt());
                    // Do not count sections without translucent data
                    if(section == null || section.getTranslucencySortStates().isEmpty()) {
                        continue;
                    }

                    sectionCounts[section.getHighestSortingLevel().ordinal()]++;
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Sorting: ");
        TranslucentQuadAnalyzer.Level[] values = TranslucentQuadAnalyzer.Level.VALUES;
        for (int i = 0; i < values.length; i++) {
            TranslucentQuadAnalyzer.Level level = values[i];
            sb.append(level.name());
            sb.append('=');
            sb.append(sectionCounts[level.ordinal()]);
            if((i + 1) < values.length) {
                sb.append(", ");
            }
        }

        list.add(sb.toString());

        return list;
    }

    private Object2LongMap<TerrainRenderPass> computeRenderPassTimingsMap() {
        Object2LongOpenHashMap<TerrainRenderPass> map = new Object2LongOpenHashMap<>();
        for (var entry : renderPassDrawTimers.entrySet()) {
            map.put(entry.getKey(), entry.getValue().getLastTime());
        }
        return map;
    }

    protected final Supplier<Object2LongMap<TerrainRenderPass>> renderPassTimingsDebounced = new ExpiringSupplier<>(this::computeRenderPassTimingsMap, 1, TimeUnit.SECONDS);

    public Collection<String> getDebugStrings() {
        List<String> list = new ArrayList<>();

        int count = 0, indexCount = 0;

        long deviceUsed = 0;
        long deviceAllocated = 0;

        long indexUsed = 0, indexAllocated = 0;

        for (var region : this.regions.getLoadedRegions()) {
            for (var resources : region.getAllResources()) {
                var buffer = resources.getGeometryArena();

                deviceUsed += buffer.getDeviceUsedMemoryL();
                deviceAllocated += buffer.getDeviceAllocatedMemoryL();

                var indexBuffer = resources.getIndexArena();

                if (indexBuffer != null) {
                    indexUsed += indexBuffer.getDeviceUsedMemoryL();
                    indexAllocated += indexBuffer.getDeviceAllocatedMemoryL();
                    indexCount++;
                }

                count++;
            }
        }

        list.add(String.format("G: %d/%d, I: %d/%d MiB (%d buffers)", MathUtil.toMib(deviceUsed), MathUtil.toMib(deviceAllocated), MathUtil.toMib(indexUsed), MathUtil.toMib(indexAllocated), count));
        list.add(String.format("Transfer Queue: %s", this.regions.getStagingBuffer().toString()));

        var rebuildLists = this.getCurrentRenderListManager().getRebuildLists();

        list.add(String.format("Chunk Queues: U=%02d (P0=%03d | P1=%03d | P2=%03d)",
                this.getPendingUploadCount(),
                rebuildLists.getUpdateCount(ChunkUpdateType.IMPORTANT_REBUILD),
                rebuildLists.getUpdateCount(ChunkUpdateType.REBUILD),
                rebuildLists.getUpdateCount(ChunkUpdateType.INITIAL_BUILD)
        ));

        var debugStats = renderListManager.getDebugStatistics();

        var counts = debugStats.renderPassCounts().object2IntEntrySet().stream().sorted(Comparator.comparingInt(e -> -e.getIntValue())).iterator();

        var timingMap = renderPassTimingsDebounced.get();

        while (counts.hasNext()) {
            var entry = counts.next();
            var duration = timingMap.getLong(entry.getKey());
            String time;
            if (duration == 0) {
                time = "?? ms";
            } else {
                time = TimeUtil.stringifyTime(duration, TimeUnit.NANOSECONDS);
            }

            list.add(entry.getKey().name() + " - " + entry.getIntValue() + " sections, " + time);
        }

        if (renderListManager.getRenderLists().getPasses().stream().anyMatch(TerrainRenderPass::isSorted)) {
            list.add(debugStats.getSortingString());
        }

        return list;
    }

    public static final int BENCHMARK_COUNTER_COUNT = 11;

    public void writeBenchmarkCounters(int[] target, int offset) {
        var rebuildLists = this.getCurrentRenderListManager().getRebuildLists();

        target[offset] = this.getVisibleChunkCount();
        target[offset + 1] = this.getTotalSections();
        target[offset + 2] = this.getPendingUploadCount();
        target[offset + 3] = this.builder.getScheduledJobCount();
        target[offset + 4] = this.builder.getBusyThreadCount();
        target[offset + 5] = rebuildLists.getUpdateCount(ChunkUpdateType.IMPORTANT_REBUILD);
        target[offset + 6] = rebuildLists.getUpdateCount(ChunkUpdateType.REBUILD);
        target[offset + 7] = rebuildLists.getUpdateCount(ChunkUpdateType.INITIAL_BUILD);
        target[offset + 8] = rebuildLists.getUpdateCount(ChunkUpdateType.IMPORTANT_SORT);
        target[offset + 9] = rebuildLists.getUpdateCount(ChunkUpdateType.SORT);
        target[offset + 10] = rebuildLists.hasAdditionalUpdates() ? 1 : 0;
    }

    private RenderListManager getCurrentRenderListManager() {
        return isInShadowPass() ? this.shadowRenderListManager : this.renderListManager;
    }

    public SortedRenderLists getRenderLists() {
        return this.getCurrentRenderListManager().getRenderLists();
    }

    public boolean isSectionBuilt(int x, int y, int z) {
        var section = this.getRenderSection(x, y, z);
        return section != null && section.isBuilt();
    }

    public void onChunkAdded(int x, int z) {
        for (int y = this.minSection; y < this.maxSection; y++) {
            this.onSectionAdded(x, y, z);
        }
    }

    public void onChunkRemoved(int x, int z) {
        for (int y = this.minSection; y < this.maxSection; y++) {
            this.onSectionRemoved(x, y, z);
        }
    }

    public void toggleRenderingForTerrainPass(TerrainRenderPass pass) {
        if(this.disabledRenderPasses.contains(pass)) {
            this.disabledRenderPasses.remove(pass);
        } else {
            this.disabledRenderPasses.add(pass);
        }
    }

    public final Collection<RenderSection> getSectionsWithGlobalEntities() {
        return ReferenceSets.unmodifiable(this.sectionsWithGlobalEntities);
    }

    public String getTickerDebugString() {
        return this.getCurrentRenderListManager().getTickerDebugString();
    }
}
