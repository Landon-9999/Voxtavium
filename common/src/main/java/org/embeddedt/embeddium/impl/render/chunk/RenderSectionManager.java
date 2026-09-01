package org.embeddedt.embeddium.impl.render.chunk;

import it.unimi.dsi.fastutil.longs.Long2ReferenceMap;
import it.unimi.dsi.fastutil.longs.Long2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.objects.*;
import org.embeddedt.embeddium.impl.common.util.TimeUtil;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.embeddedt.embeddium.impl.gl.profiling.TimerQueryManager;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildContext;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkTaskOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkBuilder;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobResult;
import org.embeddedt.embeddium.impl.render.chunk.compile.executor.ChunkJobCollector;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderSortTask;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderTask;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltSectionMeshParts;
import org.embeddedt.embeddium.impl.render.chunk.data.MinecraftBuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList;
import org.embeddedt.embeddium.impl.render.chunk.lists.RenderListManager;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionGraph;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionTicker;
import org.embeddedt.embeddium.impl.render.chunk.lists.SortedRenderLists;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.GraphDirection;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.GraphDirectionSet;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.VisibilityEncoding;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegionManager;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderFogComponent;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.common.util.MathUtil;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.embeddedt.embeddium.impl.util.iterator.ByteIterator;
import org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadAnalyzer;
import org.embeddedt.embeddium.impl.util.suppliers.ExpiringSupplier;
import org.jetbrains.annotations.MustBeInvokedByOverriders;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3i;
import org.joml.Vector3ic;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public abstract class RenderSectionManager {
    private final ChunkBuilder builder;

    private final Thread renderThread = Thread.currentThread();

    private final RenderRegionManager regions;

    private final Long2ReferenceMap<RenderSection> sectionByPosition = new Long2ReferenceOpenHashMap<>();

    private final ConcurrentLinkedDeque<ChunkJobResult<? extends ChunkTaskOutput>> buildResults = new ConcurrentLinkedDeque<>();
    private final ConcurrentLinkedDeque<Runnable> asyncSubmittedTasks = new ConcurrentLinkedDeque<>();
    private final ReferenceSet<RenderSection> pendingRebuilds = new ReferenceOpenHashSet<>();
    private final EnumMap<ChunkUpdateType, ReferenceSet<RenderSection>> rebuildQueueMembership = new EnumMap<>(ChunkUpdateType.class);

    private final ChunkRenderer chunkRenderer;

    private final int renderDistance;

    protected @Nullable Vector3ic lastCameraPosition;
    protected Vector3d cameraPosition = new Vector3d();
    private boolean lastCameraOcclusionEnabled;
    private int lastCameraSectionDirections = -1;
    private int lastLegacyCameraSectionDirections = -1;
    private int lastCameraEnclosureSections = -1;
    private Vector3ic lastCameraSectionPosition;

    private final RenderPassConfiguration<?> renderPassConfiguration;
    private final boolean useSeparateSortOutput;

    private final Set<TerrainRenderPass> disabledRenderPasses;

    private final int minSection, maxSection;

    @Nullable
    private final SectionGraph sectionGraph;
    private final boolean useLatticeOcclusionTraversal;
    private boolean mainGraphPreparedByShadow;

    private final RenderSection.MetadataSink metadataSink = this::pushSectionMetadata;

    protected final RenderListManager renderListManager;

    @Nullable
    protected final RenderListManager shadowRenderListManager;

    protected final ReferenceSet<RenderSection> sectionsWithGlobalEntities = new ReferenceOpenHashSet<>();

    private final Object2ObjectOpenHashMap<TerrainRenderPass, TimerQueryManager> renderPassDrawTimers = new Object2ObjectOpenHashMap<>();

    @Deprecated
    public RenderSectionManager(RenderPassConfiguration<?> configuration, Supplier<ChunkBuildContext> contextSupplier,
                                BiFunction<RenderDevice, RenderPassConfiguration<?>, ChunkRenderer> chunkRenderer,
                                int renderDistance, CommandList commandList, int minSection, int maxSection,
                                int requestedThreads) {
        this(configuration, contextSupplier, chunkRenderer, renderDistance, commandList, minSection, maxSection,
                requestedThreads, false, false);
    }

    public RenderSectionManager(RenderPassConfiguration<?> configuration, Supplier<ChunkBuildContext> contextSupplier,
                                BiFunction<RenderDevice, RenderPassConfiguration<?>, ChunkRenderer> chunkRenderer,
                                int renderDistance, CommandList commandList, int minSection, int maxSection,
                                int requestedThreads, boolean hasShadowPass) {
        this(configuration, contextSupplier, chunkRenderer, renderDistance, commandList, minSection, maxSection,
                requestedThreads, hasShadowPass, false);
    }

    public RenderSectionManager(RenderPassConfiguration<?> configuration, Supplier<ChunkBuildContext> contextSupplier,
                                BiFunction<RenderDevice, RenderPassConfiguration<?>, ChunkRenderer> chunkRenderer,
                                int renderDistance, CommandList commandList, int minSection, int maxSection,
                                int requestedThreads, boolean hasShadowPass, boolean useLatticeOcclusionTraversal) {
        this(configuration, contextSupplier, chunkRenderer, renderDistance, commandList, minSection, maxSection,
                requestedThreads, hasShadowPass, useLatticeOcclusionTraversal, false);
    }

    public RenderSectionManager(RenderPassConfiguration<?> configuration, Supplier<ChunkBuildContext> contextSupplier,
                                BiFunction<RenderDevice, RenderPassConfiguration<?>, ChunkRenderer> chunkRenderer,
                                int renderDistance, CommandList commandList, int minSection, int maxSection,
                                int requestedThreads, boolean hasShadowPass, boolean useLatticeOcclusionTraversal,
                                boolean useCompactRenderData) {
        this(configuration, contextSupplier, chunkRenderer, renderDistance, commandList, minSection, maxSection,
                requestedThreads, hasShadowPass, useLatticeOcclusionTraversal, useCompactRenderData, false);
    }

    public RenderSectionManager(RenderPassConfiguration<?> configuration, Supplier<ChunkBuildContext> contextSupplier,
                                BiFunction<RenderDevice, RenderPassConfiguration<?>, ChunkRenderer> chunkRenderer,
                                int renderDistance, CommandList commandList, int minSection, int maxSection,
                                int requestedThreads, boolean hasShadowPass, boolean useLatticeOcclusionTraversal,
                                boolean useCompactRenderData, boolean useSeparateSortOutput) {
        this.chunkRenderer = chunkRenderer.apply(RenderDevice.INSTANCE, configuration);

        this.renderPassConfiguration = configuration;
        this.useSeparateSortOutput = useSeparateSortOutput;

        for (var type : ChunkUpdateType.values()) {
            this.rebuildQueueMembership.put(type, new ReferenceOpenHashSet<>());
        }

        this.builder = new ChunkBuilder(this::managedBlock, contextSupplier, requestedThreads);

        this.renderDistance = renderDistance;

        this.regions = new RenderRegionManager(commandList, this.renderPassConfiguration, useCompactRenderData);

        this.minSection = minSection;
        this.maxSection = maxSection;
        this.useLatticeOcclusionTraversal = useLatticeOcclusionTraversal;
        AsyncOcclusionMode asyncOcclusionMode = this.getAsyncOcclusionMode();
        boolean useAsyncMainGraphSearch = asyncOcclusionMode == AsyncOcclusionMode.EVERYTHING;
        this.sectionGraph = this.useLatticeOcclusionTraversal
                ? new SectionGraph(this.minSection, this.maxSection, hasShadowPass,
                        asyncOcclusionMode != AsyncOcclusionMode.NONE)
                : null;
        this.renderListManager = new RenderListManager(this.minSection, this.maxSection,
                useAsyncMainGraphSearch, this.createSectionTicker(),
                this.sectionGraph, this.useLatticeOcclusionTraversal);
        if (hasShadowPass) {
            if (this.useLatticeOcclusionTraversal) {
                this.shadowRenderListManager = new RenderListManager(this.minSection, this.maxSection,
                        asyncOcclusionMode != AsyncOcclusionMode.NONE, this.createSectionTicker(),
                        this.sectionGraph, true, true);
            } else {
                this.shadowRenderListManager = new RenderListManager(this.minSection, this.maxSection,
                        asyncOcclusionMode != AsyncOcclusionMode.NONE, this.createSectionTicker());
            }
        } else {
            this.shadowRenderListManager = null;
        }

        this.disabledRenderPasses = new ReferenceArraySet<>();
    }

    protected abstract AsyncOcclusionMode getAsyncOcclusionMode();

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

    protected boolean isDebugInfoShown() {
        return false;
    }

    public void update(Viewport positionedViewport, int frame, boolean spectator) {
        this.updateCameraPosition(positionedViewport);

        if (!this.isInShadowPass() && this.mainGraphPreparedByShadow) {
            this.mainGraphPreparedByShadow = false;
        } else {
            this.createTerrainRenderList(positionedViewport, frame, spectator);
        }

        if (isInShadowPass()) {
            return;
        }

        this.checkTranslucencyChange();
    }

    public void updateForShadowPass(Viewport playerViewport,
                                    Viewport shadowViewport,
                                    int frame,
                                    boolean spectator,
                                    float lightX,
                                    float lightY,
                                    float lightZ) {
        if (!this.useLatticeOcclusionTraversal || this.shadowRenderListManager == null) {
            throw new IllegalStateException("Flat shadow traversal is not configured");
        }

        this.updateCameraPosition(playerViewport);
        this.mainGraphPreparedByShadow = true;

        if (this.renderListManager.isNeedsUpdate()) {
            this.startTerrainGraphUpdate(this.renderListManager, playerViewport, frame, spectator, true);
        }

        this.shadowRenderListManager.startShadowGraphUpdate(shadowViewport, frame, this.getSearchDistance(),
                lightX, lightY, lightZ, !this.shouldRespectUpdateTaskQueueSizeLimit());
    }

    private void updateCameraPosition(Viewport viewport) {
        this.lastCameraPosition = viewport.getBlockCoord();
        var transform = viewport.getTransform();
        this.cameraPosition = new Vector3d(transform.x, transform.y, transform.z);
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
        var rebuildLists = renderListManager.getRebuildLists().byUpdateType();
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
            ByteIterator sectionIterator = entry.sectionsWithGeometryIterator(false);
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
                    rebuildLists.get(update).add(section);

                    section.lastCameraX = cameraPosition.x;
                    section.lastCameraY = cameraPosition.y;
                    section.lastCameraZ = cameraPosition.z;
                }
            }
        }
    }

    protected abstract boolean shouldRespectUpdateTaskQueueSizeLimit();

    private void createTerrainRenderList(Viewport viewport, int frame, boolean spectator) {
        this.startTerrainGraphUpdate(this.getCurrentRenderListManager(), viewport, frame, spectator,
                !this.isInShadowPass());
    }

    private void startTerrainGraphUpdate(RenderListManager manager,
                                         Viewport viewport,
                                         int frame,
                                         boolean spectator,
                                         boolean mainTraversal) {
        final var searchDistance = this.getSearchDistance();

        if (this.useLatticeOcclusionTraversal && mainTraversal) {
            Objects.requireNonNull(this.sectionGraph).ensureWindowCovers(viewport.getChunkCoord(), searchDistance);
        }

        final var useOcclusionCulling = this.shouldUseOcclusionCulling(viewport, spectator);
        final var cameraSectionDirections = useOcclusionCulling ? this.getCameraSectionDirections(viewport) : -1;
        final var cameraOcclusionSections = useOcclusionCulling ? this.getCameraOcclusionSections(viewport) : null;

        if (mainTraversal) {
            var cameraSection = viewport.getChunkCoord();
            this.lastCameraOcclusionEnabled = useOcclusionCulling;
            this.lastCameraSectionDirections = cameraSectionDirections;
            this.lastCameraEnclosureSections = cameraOcclusionSections == null ? -1 : cameraOcclusionSections.size();
            this.lastLegacyCameraSectionDirections = VisibilityEncoding.getConnections(
                    this.renderListManager.getVisibilityData(cameraSection.x(), cameraSection.y(), cameraSection.z()));
            this.lastCameraSectionPosition = new Vector3i(cameraSection);
        }

        manager.startGraphUpdate(viewport, frame, searchDistance, useOcclusionCulling,
                cameraSectionDirections, cameraOcclusionSections, !this.shouldRespectUpdateTaskQueueSizeLimit());
    }

    protected int getCameraSectionDirections(Viewport viewport) {
        return -1;
    }

    protected @Nullable LongSet getCameraOcclusionSections(Viewport viewport) {
        return null;
    }

    protected abstract boolean useFogOcclusion();

    private float getSearchDistance() {
        float distance;

        if (this.useFogOcclusion()) {
            distance = this.getEffectiveRenderDistance();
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
        if (this.sectionGraph != null) {
            renderSection.setMetadataSink(this.metadataSink);
        }

        this.sectionByPosition.put(key, renderSection);

        this.renderListManager.attachRenderSection(renderSection);
        if (this.shadowRenderListManager != null) {
            this.shadowRenderListManager.attachRenderSection(renderSection);
        }
        if (this.sectionGraph != null) {
            this.sectionGraph.attachRenderSection(renderSection);
        }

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

        this.pendingRebuilds.remove(section);

        RenderRegion region = section.getRegion();

        if (region != null) {
            region.removeSection(section);
        }

        this.updateSectionInfo(section, null);

        this.renderListManager.detachRenderSection(section);
        if (this.shadowRenderListManager != null) {
            this.shadowRenderListManager.detachRenderSection(section);
        }
        if (this.sectionGraph != null) {
            this.sectionGraph.detachRenderSection(section);
        }

        section.delete();

        this.markGraphDirty();
    }

    public void renderLayer(ChunkRenderMatrices matrices, TerrainRenderPass pass, CameraTransform occlusionCamera, CameraTransform camera) {
        if (disabledRenderPasses.contains(pass)) {
            return;
        }

        GpuProfiler.Section gpuSection = this.isInShadowPass()
                ? GpuProfiler.Section.SHADOW_TERRAIN
                : GpuProfiler.Section.TERRAIN;
        GpuProfiler.start(gpuSection);

        RenderDevice device = RenderDevice.INSTANCE;
        CommandList commandList = device.createCommandList();

        boolean shouldProfile = isDebugInfoShown();

        TimerQueryManager timer = null;

        if (shouldProfile) {
            timer = renderPassDrawTimers.computeIfAbsent(pass, $ -> new TimerQueryManager());
            timer.startProfiling();
        }

        this.chunkRenderer.render(matrices, commandList, this.getCurrentRenderListManager().getRenderLists(), pass, occlusionCamera, camera);

        if (shouldProfile) {
            timer.finishProfiling();
        }

        commandList.flush();
        GpuProfiler.finish(gpuSection);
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

    private void enqueuePendingRebuilds() {
        if (this.pendingRebuilds.isEmpty()) {
            return;
        }

        var queues = this.getCurrentRenderListManager().getRebuildLists().byUpdateType();

        for (var entry : queues.entrySet()) {
            var membership = this.rebuildQueueMembership.get(entry.getKey());
            membership.clear();
            membership.addAll(entry.getValue());
        }

        var iterator = this.pendingRebuilds.iterator();

        while (iterator.hasNext()) {
            RenderSection section = iterator.next();
            ChunkUpdateType type = section.getPendingUpdate();

            if (section.isDisposed() || type == null) {
                iterator.remove();
            } else if (section.getBuildCancellationToken() == null) {
                var queue = queues.get(type);

                if (this.rebuildQueueMembership.get(type).add(section)) {
                    queue.add(section);
                }
            }
        }
    }

    public void updateChunks(boolean updateImmediately) {
        this.regions.update();
        this.enqueuePendingRebuilds();

        if (!rebuildListHasUpdates()) {
            return;
        }

        var blockingRebuilds = new ChunkJobCollector(Integer.MAX_VALUE, this.buildResults::add);
        var deferredRebuilds = new ChunkJobCollector(this.builder.getSchedulingBudget(), this.buildResults::add);

        this.submitRebuildTasks(blockingRebuilds, ChunkUpdateType.IMPORTANT_REBUILD);
        this.submitRebuildTasks(blockingRebuilds, ChunkUpdateType.IMPORTANT_SORT);
        this.submitRebuildTasks(updateImmediately ? blockingRebuilds : deferredRebuilds, ChunkUpdateType.REBUILD);
        this.submitRebuildTasks(updateImmediately ? blockingRebuilds : deferredRebuilds, ChunkUpdateType.INITIAL_BUILD);

        // Count sort tasks as requiring a quarter of the resources of a mesh task
        var deferredSorts = new ChunkJobCollector(Math.max(4, this.builder.getSchedulingBudget() * 4), this.buildResults::add);
        this.submitRebuildTasks(updateImmediately ? blockingRebuilds : deferredSorts, ChunkUpdateType.SORT);

        blockingRebuilds.awaitCompletion(this.builder);

        // Tick singlethreaded rebuilds
        this.builder.tick();
    }

    public void uploadChunks() {
        var results = this.collectChunkBuildResults();

        if (results.isEmpty()) {
            return;
        }

        // Ensure occlusion threads are stopped at this point, as we're about to mutate render section data.
        this.finishAllGraphUpdates();

        this.processChunkBuildResults(results);

        for (var result : results) {
            result.delete();
        }
    }

    public final void tickVisibleRenders() {
        this.getCurrentRenderListManager().tickVisibleRenders();
    }

    private void processChunkBuildResults(ArrayList<ChunkTaskOutput> results) {
        var filtered = filterChunkBuildResults(results);

        this.regions.uploadMeshes(RenderDevice.INSTANCE.createCommandList(), filtered);

        for (var result : filtered) {
            if (result instanceof ChunkBuildOutput buildResult && buildResult.info != null) {
                // The chunk graph must be rebuilt whenever a section is remeshed, in order to consider changes in
                // geometry, visibility data, etc.
                this.markGraphDirty();

                this.updateSectionInfo(result.render, buildResult.info);
                // We only change the translucency info on full rebuilds, as sorts can keep using the same data
                this.updateTranslucencyInfo(result.render, buildResult.meshes);
            }

            var job = result.render.getBuildCancellationToken();

            if (job != null && result.buildTime >= result.render.getLastSubmittedFrame()) {
                result.render.setBuildCancellationToken(null);

                if (result.render.getPendingUpdate() != null) {
                    this.markGraphDirty();
                }
            }

            result.render.setLastBuiltFrame(result.buildTime);
        }
    }

    private void updateTranslucencyInfo(RenderSection render, Map<TerrainRenderPass, BuiltSectionMeshParts> meshes) {
        Map<TerrainRenderPass, TranslucentQuadAnalyzer.SortState> sortStates = new Reference2ObjectArrayMap<>();
        for(var entry : meshes.entrySet()) {
            if(entry.getKey().isSorted()) {
                sortStates.put(entry.getKey(), entry.getValue().getSortState().compactForStorage());
            }
        }
        render.setTranslucencySortStates(sortStates.isEmpty() ? Collections.emptyMap() : sortStates);
    }

    private void pushSectionMetadata(RenderSection section) {
        Objects.requireNonNull(this.sectionGraph).updateSectionMetadata(
                section.getChunkX(), section.getChunkY(), section.getChunkZ(),
                section.getPackedMetadata(), this::markGraphDirty);
    }

    @MustBeInvokedByOverriders
    protected boolean updateSectionInfo(RenderSection render, @Nullable BuiltRenderSectionData info) {
        render.setInfo(info);
        long visibilityData = info != null ? info.visibilityData : VisibilityEncoding.NULL;
        this.renderListManager.updateVisibilityData(render.getChunkX(), render.getChunkY(), render.getChunkZ(), visibilityData);
        if (this.shadowRenderListManager != null) {
            this.shadowRenderListManager.updateVisibilityData(render.getChunkX(), render.getChunkY(), render.getChunkZ(), visibilityData);
        }

        if (!(info instanceof MinecraftBuiltRenderSectionData<?, ?> data)) {
            this.sectionsWithGlobalEntities.remove(render);
        } else if (!data.globalBlockEntities.isEmpty()) {
            this.sectionsWithGlobalEntities.add(render);
        }

        return true;
    }

    private static List<ChunkTaskOutput> filterChunkBuildResults(ArrayList<ChunkTaskOutput> outputs) {
        var map = new Reference2ReferenceLinkedOpenHashMap<RenderSection, ChunkTaskOutput>();

        for (var output : outputs) {
            if (output.render.isDisposed() || output.render.getLastBuiltFrame() > output.buildTime) {
                continue;
            }

            var render = output.render;
            var previous = map.get(render);

            if (previous == null || previous.buildTime < output.buildTime) {
                map.put(render, output);
            }
        }

        return new ArrayList<>(map.values());
    }

    private ArrayList<ChunkTaskOutput> collectChunkBuildResults() {
        ArrayList<ChunkTaskOutput> results = new ArrayList<>();
        ChunkJobResult<? extends ChunkTaskOutput> result;

        while ((result = this.buildResults.poll()) != null) {
            results.add(result.unwrap());
        }

        return results;
    }

    private void submitRebuildTasks(ChunkJobCollector collector, ChunkUpdateType type) {
        var queue = this.getCurrentRenderListManager().getRebuildLists().byUpdateType().get(type);

        while (!queue.isEmpty() && collector.canOffer()) {
            RenderSection section = queue.remove();

            if (section.isDisposed()) {
                continue;
            }

            // Because Sodium creates the update queue on the frame before it's processed,
            // the update type might no longer match. Filter out such a scenario.
            if (section.getPendingUpdate() != type) {
                continue;
            }

            int buildTime = section.getLastSubmittedFrame() + 1;
            ChunkBuilderTask<? extends ChunkTaskOutput> task = type.isSort()
                    ? this.createSortTask(section, buildTime)
                    : this.createRebuildTask(section, buildTime);

            if (task == null && type.isSort()) {
                // Ignore sorts that became invalid
                section.setPendingUpdate(null);
                continue;
            }

            if (task != null) {
                var job = this.builder.scheduleTask(task, type.isImportant(), collector::onJobFinished);
                collector.addSubmittedJob(job);

                section.setBuildCancellationToken(job);

                if (!type.isSort()) {
                    // Prevent further sorts from being performed on this section
                    section.setNeedsDynamicTranslucencySorting(false);
                }
            } else {
                var result = ChunkJobResult.successfully(new ChunkBuildOutput(section, RenderSection.EMPTY_DATA, Reference2ReferenceMaps.emptyMap(), buildTime));
                this.buildResults.add(result);

                section.setBuildCancellationToken(null);
            }

            section.setLastSubmittedFrame(buildTime);
            section.setPendingUpdate(null);
            this.pendingRebuilds.remove(section);
        }
    }

    protected abstract @Nullable ChunkBuilderTask<ChunkBuildOutput> createRebuildTask(RenderSection render, int frame);

    public ChunkBuilderSortTask createSortTask(RenderSection render, int frame) {
        if(!render.isNeedsDynamicTranslucencySorting())
            return null;
        return new ChunkBuilderSortTask(render, (float)cameraPosition.x, (float)cameraPosition.y,
                (float)cameraPosition.z, frame, render.getTranslucencySortStates(),
                this.renderPassConfiguration, this.useSeparateSortOutput);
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

    public void finishAllGraphUpdates() {
        this.renderListManager.finishPreviousGraphUpdate();
        if (this.shadowRenderListManager != null) {
            this.shadowRenderListManager.finishPreviousGraphUpdate();
        }
    }

    public boolean needsUpdate() {
        if (this.isInShadowPass()) {
            return this.getCurrentRenderListManager().isNeedsUpdate();
        }

        return this.mainGraphPreparedByShadow || this.renderListManager.isNeedsUpdate();
    }

    public ChunkBuilder getBuilder() {
        return this.builder;
    }

    public void destroy() {
        this.finishAllGraphUpdates();

        this.builder.shutdown();

        for (var result : this.collectChunkBuildResults()) {
            result.delete();
        }

        this.renderListManager.destroy();
        if (this.shadowRenderListManager != null) {
            this.shadowRenderListManager.destroy();
        }
        if (this.sectionGraph != null) {
            this.sectionGraph.destroy();
        }

        try (CommandList commandList = RenderDevice.INSTANCE.createCommandList()) {
            this.regions.delete(commandList);
            this.chunkRenderer.delete(commandList);
        }

        this.renderPassDrawTimers.values().forEach(TimerQueryManager::close);
        this.renderPassDrawTimers.clear();

        this.sectionsWithGlobalEntities.clear();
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

    public RenderPassConfiguration<?> getRenderPassConfiguration() {
        return this.renderPassConfiguration;
    }

    public static final int BENCHMARK_COUNTER_COUNT = 11;

    public void writeBenchmarkCounters(int[] target, int offset) {
        var rebuildLists = this.getCurrentRenderListManager().getRebuildLists();
        var queues = rebuildLists.byUpdateType();

        target[offset] = this.getVisibleChunkCount();
        target[offset + 1] = this.getTotalSections();
        target[offset + 2] = this.buildResults.size();
        target[offset + 3] = this.builder.getScheduledJobCount();
        target[offset + 4] = this.builder.getBusyThreadCount();
        target[offset + 5] = queues.get(ChunkUpdateType.IMPORTANT_REBUILD).size();
        target[offset + 6] = queues.get(ChunkUpdateType.REBUILD).size();
        target[offset + 7] = queues.get(ChunkUpdateType.INITIAL_BUILD).size();
        target[offset + 8] = queues.get(ChunkUpdateType.IMPORTANT_SORT).size();
        target[offset + 9] = queues.get(ChunkUpdateType.SORT).size();
        target[offset + 10] = rebuildLists.hasAdditionalUpdates() ? 1 : 0;
    }

    public void scheduleAsyncTask(Runnable runnable) {
        asyncSubmittedTasks.add(runnable);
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

    protected void scheduleSectionForRebuild(int x, int y, int z, boolean important) {
        RenderSection section = this.sectionByPosition.get(PositionUtil.packSection(x, y, z));

        if (section != null) {
            ChunkUpdateType pendingUpdate;

            if (allowImportantRebuilds() && (important || this.shouldPrioritizeRebuild(section))) {
                pendingUpdate = ChunkUpdateType.IMPORTANT_REBUILD;
            } else {
                pendingUpdate = ChunkUpdateType.REBUILD;
            }

            if (section.requestUpdate(pendingUpdate)) {
                this.markGraphDirty();
            }

            this.pendingRebuilds.add(section);
        }
    }

    private static final float NEARBY_REBUILD_DISTANCE = MathUtil.square(16.0f);

    private boolean shouldPrioritizeRebuild(RenderSection section) {
        return this.lastCameraPosition != null && section.getSquaredDistanceFromBlockCenter(this.lastCameraPosition.x(), this.lastCameraPosition.y(), this.lastCameraPosition.z()) < NEARBY_REBUILD_DISTANCE;
    }

    protected abstract boolean allowImportantRebuilds();

    private float getEffectiveRenderDistance() {
        var color = ChunkShaderFogComponent.FOG_SERVICE.getFogColor();
        var alpha = color[3];
        var distance = ChunkShaderFogComponent.FOG_SERVICE.getFogCutoff();

        var renderDistance = this.getRenderDistance();

        // The fog must be fully opaque in order to skip rendering of chunks behind it
        if (Math.abs(alpha - 1.0f) >= 1.0E-5F) {
            return renderDistance;
        }

        return Math.min(renderDistance, distance + 0.5f);
    }

    private float getRenderDistance() {
        return this.renderDistance * 16.0f;
    }

    private RenderSection getRenderSection(int x, int y, int z) {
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
            var listIter = renderList.sectionsWithGeometryIterator(false);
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

        var rebuildLists = this.getCurrentRenderListManager().getRebuildLists().byUpdateType();

        list.add(String.format("Chunk Queues: U=%02d (P0=%03d | P1=%03d | P2=%03d)%s",
                this.buildResults.size(),
                rebuildLists.get(ChunkUpdateType.IMPORTANT_REBUILD).size(),
                rebuildLists.get(ChunkUpdateType.REBUILD).size(),
                rebuildLists.get(ChunkUpdateType.INITIAL_BUILD).size(),
                this.getCurrentRenderListManager().getRebuildLists().hasAdditionalUpdates() ? "(++)" : ""
        ));

        if (this.lastCameraSectionPosition != null) {
            list.add(String.format("Occlusion: %s, camera seed=%s, legacy seed=%s, enclosure=%s, section=%d/%d/%d",
                    this.lastCameraOcclusionEnabled ? "on" : "off",
                    formatDirections(this.lastCameraSectionDirections),
                    formatDirections(this.lastLegacyCameraSectionDirections),
                    this.lastCameraEnclosureSections < 0 ? "open" : this.lastCameraEnclosureSections + " sections",
                    this.lastCameraSectionPosition.x(),
                    this.lastCameraSectionPosition.y(),
                    this.lastCameraSectionPosition.z()));
        }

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

    private static String formatDirections(int directions) {
        if (directions < 0) {
            return "legacy";
        }

        StringBuilder value = new StringBuilder(GraphDirection.COUNT);
        for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
            if (GraphDirectionSet.contains(directions, direction)) {
                value.append(GraphDirection.LETTERS[direction]);
            }
        }
        return value.isEmpty() ? "none" : value.toString();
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
}
