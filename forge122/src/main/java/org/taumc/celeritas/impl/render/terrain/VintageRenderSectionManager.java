package org.taumc.celeritas.impl.render.terrain;

import org.embeddedt.embeddium.impl.render.chunk.LocalSectionIndex;
import org.embeddedt.embeddium.impl.render.chunk.data.SectionRenderDataStorage;
import org.embeddedt.embeddium.impl.render.chunk.data.SectionRenderDataUnsafe;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderList;
import org.embeddedt.embeddium.impl.render.chunk.lists.ChunkRenderListIterable;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.model.quad.properties.ModelQuadFacing;
import org.embeddedt.embeddium.impl.render.viewport.frustum.ShadowCoverage;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import lombok.Getter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.render.ShaderModBridge;
import org.embeddedt.embeddium.impl.render.chunk.*;
import org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBuildOutput;
import org.embeddedt.embeddium.impl.render.chunk.compile.tasks.ChunkBuilderTask;
import org.embeddedt.embeddium.impl.render.chunk.data.BuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.data.MinecraftBuiltRenderSectionData;
import org.embeddedt.embeddium.impl.render.chunk.lists.SectionTicker;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.AsyncOcclusionMode;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.GraphDirection;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.GraphDirectionSet;
import org.embeddedt.embeddium.impl.render.chunk.occlusion.SectionVisibilityBuilder;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderInterface;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderComponent;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderTextureSlot;
import org.embeddedt.embeddium.impl.render.chunk.sprite.GenericSectionSpriteTicker;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.impl.ExtendedChunkVertex;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.embeddedt.embeddium.impl.common.util.TimeUtil;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.embeddedt.embeddium.impl.util.position.SectionPos;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20C;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.light.DynamicLighting;
import org.taumc.celeritas.impl.render.light.DynamicLightShaderComponent;
import org.taumc.celeritas.impl.render.terrain.compile.VintageChunkBuildContext;
import org.taumc.celeritas.impl.render.terrain.compile.task.ChunkBuilderMeshingTask;
import org.taumc.celeritas.impl.render.terrain.sprite.SpriteUtil;
import org.taumc.celeritas.impl.world.WorldSlice;
import org.taumc.celeritas.impl.world.cloned.ChunkRenderContext;
import org.taumc.celeritas.impl.world.cloned.ClonedChunkSectionCache;
import org.taumc.celeritas.mixin.core.terrain.ChunkProviderClientAccessor;

import java.util.Collection;
import java.util.concurrent.TimeUnit;

import java.util.List;

public class VintageRenderSectionManager extends RenderSectionManager {
    private static final int CAMERA_REGION_BLOCK_LIMIT = 524288;
    private static final int CAMERA_REGION_RETAINED_BLOCK_LIMIT = 32768;
    private static final int CAMERA_REGION_RETAINED_SECTION_LIMIT = 4096;
    private static final int BLOCK_UNAVAILABLE = -1;
    private static final int BLOCK_OUT_OF_WORLD = -2;
    private final WorldClient world;
    private final int cameraRegionRenderRadius;
    @Getter
    private final ClonedChunkSectionCache sectionCache;
    private int cachedCameraBlockX = Integer.MIN_VALUE;
    private int cachedCameraBlockY = Integer.MIN_VALUE;
    private int cachedCameraBlockZ = Integer.MIN_VALUE;
    private int cachedCameraDirections = GraphDirectionSet.ALL;
    private boolean cameraDirectionsDirty = true;
    private LongOpenHashSet cachedCameraRegionBlocks = new LongOpenHashSet();
    private LongOpenHashSet cachedCameraRegionSections = new LongOpenHashSet();
    private LongOpenHashSet cameraRegionOcclusionSections = new LongOpenHashSet();
    private LongArrayFIFOQueue cameraRegionQueue = new LongArrayFIFOQueue();
    private @Nullable LongSet cachedCameraOcclusionSections;
    private boolean cameraRegionDirty = true;
    private long cameraRegionRecomputeCount;
    private long cameraRegionFailOpenCount;
    private long cameraRegionBlockLimitCount;
    private long cameraRegionTotalNanos;
    private long cameraRegionLastNanos;
    private long cameraRegionMaxNanos;
    private int cameraRegionCurrentBlockChecks;
    private int cameraRegionLastBlockChecks;
    private int cameraRegionLastOpenBlocks;
    private int cameraRegionLastSections;
    private int cameraRegionLastOcclusionSections;
    private int cameraRegionQueuePeak;
    private CameraRegionResult cameraRegionLastResult = CameraRegionResult.COMPLETE;

    @Override
    public void uploadChunks() {
        if (!org.taumc.celeritas.impl.shaders.FbpPlacementRenderer.deferTerrainUploads()) {
            super.uploadChunks();
        }
    }

    public VintageRenderSectionManager(RenderPassConfiguration<?> configuration, WorldClient world, int renderDistance, CommandList commandList, int minSection, int maxSection) {
        super(configuration, () -> new VintageChunkBuildContext(world, configuration), ChunkRenderer::new,
                renderDistance, commandList, minSection, maxSection,
                CeleritasVintage.options().performance.chunkBuilderThreads,
                configuration.defaultSolidMaterial().pass.vertexType() instanceof ExtendedChunkVertex,
                CeleritasVintage.options().advanced.useFlatOcclusionTraversal);
        this.world = world;
        this.cameraRegionRenderRadius = renderDistance * 16;
        this.sectionCache = new ClonedChunkSectionCache(world);
    }

    public static VintageRenderSectionManager create(ChunkVertexType vertexType, WorldClient world, int renderDistance, CommandList commandList) {
        return new VintageRenderSectionManager(VintageRenderPassConfigurationBuilder.build(vertexType), world, renderDistance, commandList, 0, 16);
    }

    @Override
    protected AsyncOcclusionMode getAsyncOcclusionMode() {
        return CeleritasVintage.options().performance.asyncOcclusionMode;
    }

    @Override
    protected boolean shouldRespectUpdateTaskQueueSizeLimit() {
        return true;
    }

    @Override
    public boolean isInShadowPass() {
        return ShadowRenderingState.areShadowsCurrentlyBeingRendered();
    }

    @Override
    protected boolean isShadowPassBeforeTerrain() {
        return false;
    }

    @Override
    protected boolean useFogOcclusion() {
        return CeleritasVintage.options().performance.useFogOcclusion && !ShaderModBridge.areShadersEnabled();
    }

    @Override
    protected boolean shouldUseOcclusionCulling(Viewport positionedViewport, boolean spectator) {
        if (ShaderModBridge.areShadersEnabled() && this.world.provider != null && !this.world.provider.hasSkyLight()) {
            return false;
        }

        final boolean useOcclusionCulling;
        var camBlockPos = positionedViewport.getBlockCoord();
        BlockPos origin = new BlockPos(camBlockPos.x(), camBlockPos.y(), camBlockPos.z());

        if (spectator && this.world.getBlockState(origin).isOpaqueCube())
        {
            useOcclusionCulling = false;
        } else {
            useOcclusionCulling = Minecraft.getMinecraft().renderChunksMany;
        }

        return useOcclusionCulling;
    }

    private GpuProfiler.Counter shadowCoverageCounter(int x, int y, int z) {
        if (this.renderListManager.isSectionVisible(x, y, z)) {
            return GpuProfiler.Counter.SHADOW_CAMERA_SECTION_TRIANGLES;
        }
        Viewport viewport = this.shadowRenderListManager.getSearchViewport();
        if (viewport == null || !(viewport.getFrustum() instanceof ShadowCoverage coverage)) {
            return GpuProfiler.Counter.SHADOW_OTHER_TRIANGLES;
        }
        var camera = viewport.getTransform();
        float cx = ((x << 4) + 8 - camera.intX) - camera.fracX;
        float cy = ((y << 4) + 8 - camera.intY) - camera.fracY;
        float cz = ((z << 4) + 8 - camera.intZ) - camera.fracZ;
        float radius = 9.125f;
        return switch (coverage.classifyShadowCoverage(cx - radius, cy - radius, cz - radius,
                cx + radius, cy + radius, cz + radius)) {
            case VOXEL_ONLY -> GpuProfiler.Counter.SHADOW_VOXEL_ONLY_TRIANGLES;
            case CASTER -> GpuProfiler.Counter.SHADOW_EXTRA_CASTER_TRIANGLES;
            case OTHER -> GpuProfiler.Counter.SHADOW_OTHER_TRIANGLES;
        };
    }

    @Override
    protected boolean shouldUseShadowOcclusionCulling(Viewport playerViewport, boolean spectator) {
        return CeleritasVintage.options().advanced.useAggressiveShadowCasterCulling
                && this.shouldUseOcclusionCulling(playerViewport, spectator);
    }

    @Override
    protected boolean useOptimizedShadowTraversal(boolean useOptimizedTraversal) {
        return true;
    }

    @Override
    protected int getCameraSectionDirections(Viewport viewport) {
        if (!CeleritasVintage.options().performance.useCameraSectionOcclusion
                || !ShaderModBridge.areShadersEnabled()) {
            return -1;
        }

        var cameraBlock = viewport.getBlockCoord();
        if (!this.cameraDirectionsDirty
                && cameraBlock.x() == this.cachedCameraBlockX
                && cameraBlock.y() == this.cachedCameraBlockY
                && cameraBlock.z() == this.cachedCameraBlockZ) {
            return this.cachedCameraDirections;
        }

        this.cachedCameraBlockX = cameraBlock.x();
        this.cachedCameraBlockY = cameraBlock.y();
        this.cachedCameraBlockZ = cameraBlock.z();
        this.cachedCameraDirections = this.computeCameraSectionDirections(cameraBlock.x(), cameraBlock.y(), cameraBlock.z());
        this.cameraDirectionsDirty = false;

        return this.cachedCameraDirections;
    }

    @Override
    protected @Nullable LongSet getCameraOcclusionSections(Viewport viewport) {
        if (!CeleritasVintage.options().performance.useCameraSectionOcclusion
                || !ShaderModBridge.areShadersEnabled()) {
            return null;
        }

        var cameraBlock = viewport.getBlockCoord();
        long cameraBlockKey = packBlock(cameraBlock.x(), cameraBlock.y(), cameraBlock.z());
        if (this.cameraRegionDirty || !this.cachedCameraRegionBlocks.contains(cameraBlockKey)) {
            long startNanos = System.nanoTime();
            this.prepareCameraRegionContainers();
            this.cachedCameraOcclusionSections = null;
            CameraRegionResult result = this.computeCameraRegion(
                    cameraBlock.x(), cameraBlock.y(), cameraBlock.z());
            this.cachedCameraOcclusionSections = result == CameraRegionResult.COMPLETE
                    ? this.cameraRegionOcclusionSections
                    : null;
            this.cameraRegionDirty = false;
            this.recordCameraRegionResult(result, System.nanoTime() - startNanos);
        }

        return this.cachedCameraOcclusionSections;
    }

    private int computeCameraSectionDirections(int blockX, int blockY, int blockZ) {
        int sectionY = blockY >> 4;
        Chunk chunk = this.world.getChunk(blockX >> 4, blockZ >> 4);
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        if (sectionY < 0 || sectionY >= sections.length) {
            return GraphDirectionSet.ALL;
        }

        ExtendedBlockStorage section = sections[sectionY];
        if (section == Chunk.NULL_BLOCK_STORAGE || section.isEmpty()) {
            return GraphDirectionSet.ALL;
        }

        SectionVisibilityBuilder visibility = new SectionVisibilityBuilder();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (section.get(x, y, z).isOpaqueCube()) {
                        visibility.markOpaque(x, y, z);
                    }
                }
            }
        }

        return visibility.computeVisibleFacesFrom(blockX, blockY, blockZ);
    }

    private CameraRegionResult computeCameraRegion(int blockX, int blockY, int blockZ) {
        Long2ObjectMap<Chunk> loadedChunks = ((ChunkProviderClientAccessor) this.world.getChunkProvider()).celeritas$getLoadedChunks();
        LongOpenHashSet blocks = this.cachedCameraRegionBlocks;
        LongOpenHashSet sections = this.cachedCameraRegionSections;
        LongOpenHashSet occlusionSections = this.cameraRegionOcclusionSections;
        LongArrayFIFOQueue queue = this.cameraRegionQueue;
        long start = packBlock(blockX, blockY, blockZ);

        blocks.add(start);
        queue.enqueue(start);
        this.cameraRegionQueuePeak = 1;
        long startSection = PositionUtil.packSection(blockX >> 4, blockY >> 4, blockZ >> 4);
        sections.add(startSection);
        occlusionSections.add(startSection);

        this.cameraRegionCurrentBlockChecks = 1;
        int cameraOcclusion = this.getBlockOcclusion(loadedChunks, blockX, blockY, blockZ);
        if (cameraOcclusion != 0) {
            return cameraOcclusion == BLOCK_OUT_OF_WORLD
                    ? CameraRegionResult.OUT_OF_WORLD
                    : cameraOcclusion == BLOCK_UNAVAILABLE
                            ? CameraRegionResult.UNLOADED_CHUNK
                            : CameraRegionResult.CAMERA_BLOCKED;
        }
        if (this.isOpenToSky(loadedChunks, blockX, blockY, blockZ)) {
            return CameraRegionResult.OPEN_SKY;
        }

        while (!queue.isEmpty()) {
            long packed = queue.dequeueLong();
            int x = unpackBlockX(packed);
            int y = unpackBlockY(packed);
            int z = unpackBlockZ(packed);

            for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
                int adjacentX = x + GraphDirection.x(direction);
                int adjacentY = y + GraphDirection.y(direction);
                int adjacentZ = z + GraphDirection.z(direction);
                long adjacent = packBlock(adjacentX, adjacentY, adjacentZ);
                if (blocks.contains(adjacent)) {
                    continue;
                }

                this.cameraRegionCurrentBlockChecks++;
                int occlusion = this.getBlockOcclusion(loadedChunks, adjacentX, adjacentY, adjacentZ);
                if (occlusion < 0) {
                    return occlusion == BLOCK_OUT_OF_WORLD
                            ? CameraRegionResult.OUT_OF_WORLD
                            : CameraRegionResult.UNLOADED_CHUNK;
                }

                long section = PositionUtil.packSection(adjacentX >> 4, adjacentY >> 4, adjacentZ >> 4);
                sections.add(section);
                if (occlusion > 0) {
                    occlusionSections.add(section);
                    continue;
                }
                if (this.isOpenToSky(loadedChunks, adjacentX, adjacentY, adjacentZ)) {
                    return CameraRegionResult.OPEN_SKY;
                }
                if (this.isOutsideCameraRegionBounds(adjacentX, adjacentZ)) {
                    return CameraRegionResult.RENDER_BOUNDARY;
                }

                blocks.add(adjacent);
                occlusionSections.add(section);
                if (blocks.size() > CAMERA_REGION_BLOCK_LIMIT) {
                    return CameraRegionResult.BLOCK_LIMIT;
                }
                queue.enqueue(adjacent);
                this.cameraRegionQueuePeak = Math.max(this.cameraRegionQueuePeak, queue.size());
            }
        }

        return CameraRegionResult.COMPLETE;
    }

    private boolean isOpenToSky(Long2ObjectMap<Chunk> loadedChunks, int blockX, int blockY, int blockZ) {
        if (!this.world.provider.hasSkyLight()) {
            return false;
        }

        Chunk chunk = loadedChunks.get(PositionUtil.packChunk(blockX >> 4, blockZ >> 4));
        return chunk != null && blockY >= chunk.getHeightValue(blockX & 15, blockZ & 15);
    }

    private boolean isOutsideCameraRegionBounds(int blockX, int blockZ) {
        long deltaX = blockX - (long) this.cachedCameraBlockX;
        long deltaZ = blockZ - (long) this.cachedCameraBlockZ;
        long radius = this.cameraRegionRenderRadius;
        return deltaX * deltaX + deltaZ * deltaZ >= radius * radius;
    }

    private void prepareCameraRegionContainers() {
        this.cachedCameraRegionBlocks = clearOrReplace(
                this.cachedCameraRegionBlocks, CAMERA_REGION_RETAINED_BLOCK_LIMIT);
        this.cachedCameraRegionSections = clearOrReplace(
                this.cachedCameraRegionSections, CAMERA_REGION_RETAINED_SECTION_LIMIT);
        this.cameraRegionOcclusionSections = clearOrReplace(
                this.cameraRegionOcclusionSections, CAMERA_REGION_RETAINED_SECTION_LIMIT);
        if (this.cameraRegionQueuePeak > CAMERA_REGION_RETAINED_BLOCK_LIMIT) {
            this.cameraRegionQueue = new LongArrayFIFOQueue();
        } else {
            this.cameraRegionQueue.clear();
        }
        this.cameraRegionQueuePeak = 0;
    }

    private static LongOpenHashSet clearOrReplace(LongOpenHashSet set, int retainedSizeLimit) {
        if (set.size() > retainedSizeLimit) {
            return new LongOpenHashSet();
        }
        set.clear();
        return set;
    }

    private void recordCameraRegionResult(CameraRegionResult result, long elapsedNanos) {
        this.cameraRegionRecomputeCount++;
        this.cameraRegionLastResult = result;
        this.cameraRegionLastNanos = elapsedNanos;
        this.cameraRegionTotalNanos += elapsedNanos;
        this.cameraRegionMaxNanos = Math.max(this.cameraRegionMaxNanos, elapsedNanos);
        this.cameraRegionLastBlockChecks = this.cameraRegionCurrentBlockChecks;
        this.cameraRegionLastOpenBlocks = this.cachedCameraRegionBlocks.size();
        this.cameraRegionLastSections = this.cachedCameraRegionSections.size();
        this.cameraRegionLastOcclusionSections = this.cameraRegionOcclusionSections.size();
        if (result != CameraRegionResult.COMPLETE) {
            this.cameraRegionFailOpenCount++;
        }
        if (result == CameraRegionResult.BLOCK_LIMIT) {
            this.cameraRegionBlockLimitCount++;
        }
    }

    private int getBlockOcclusion(Long2ObjectMap<Chunk> loadedChunks, int blockX, int blockY, int blockZ) {
        if (blockY < 0) {
            return 1;
        }
        if (blockY >= 256) {
            return BLOCK_OUT_OF_WORLD;
        }

        Chunk chunk = loadedChunks.get(PositionUtil.packChunk(blockX >> 4, blockZ >> 4));
        if (chunk == null) {
            return BLOCK_UNAVAILABLE;
        }

        ExtendedBlockStorage section = chunk.getBlockStorageArray()[blockY >> 4];
        if (section == Chunk.NULL_BLOCK_STORAGE || section.isEmpty()) {
            return 0;
        }

        return section.get(blockX & 15, blockY & 15, blockZ & 15).isOpaqueCube() ? 1 : 0;
    }

    private static long packBlock(int x, int y, int z) {
        return ((long) x & 0x3FFFFFFL) << 38
                | ((long) y & 0xFFFL) << 26
                | ((long) z & 0x3FFFFFFL);
    }

    private static int unpackBlockX(long packed) {
        return (int) (packed >> 38);
    }

    private static int unpackBlockY(long packed) {
        return (int) (packed >> 26 & 0xFFFL);
    }

    private static int unpackBlockZ(long packed) {
        return (int) (packed << 38 >> 38);
    }

    @Override
    public Collection<String> getDebugStrings() {
        Collection<String> strings = super.getDebugStrings();
        if (ShaderModBridge.areShadersEnabled() && this.shadowRenderListManager != null) {
            var shadowStats = this.shadowRenderListManager.getShadowSearchStatistics();
            if (shadowStats != null) {
                strings.add("Shadow search: %s, main visible roots=%d, shadow visible sections=%d".formatted(
                        shadowStats.optimized() ? "optimized" : "fallback",
                        shadowStats.mainVisibleRoots(), shadowStats.visibleSections()));
            }
        }
        if (this.cameraRegionRecomputeCount == 0) {
            return strings;
        }

        long averageNanos = this.cameraRegionRecomputeCount == 0
                ? 0L
                : this.cameraRegionTotalNanos / this.cameraRegionRecomputeCount;
        strings.add("Camera Region: last=%s, max=%s, avg=%s, runs=%d, fail-open=%d, capped=%d".formatted(
                TimeUtil.stringifyTime(this.cameraRegionLastNanos, TimeUnit.NANOSECONDS),
                TimeUtil.stringifyTime(this.cameraRegionMaxNanos, TimeUnit.NANOSECONDS),
                TimeUtil.stringifyTime(averageNanos, TimeUnit.NANOSECONDS),
                this.cameraRegionRecomputeCount,
                this.cameraRegionFailOpenCount,
                this.cameraRegionBlockLimitCount));
        strings.add("Camera Region Result: %s, checks=%d, open=%d, sections=%d, occlusion=%d".formatted(
                this.cameraRegionLastResult.label,
                this.cameraRegionLastBlockChecks,
                this.cameraRegionLastOpenBlocks,
                this.cameraRegionLastSections,
                this.cameraRegionLastOcclusionSections));
        return strings;
    }

    private enum CameraRegionResult {
        COMPLETE("complete"),
        CAMERA_BLOCKED("camera-blocked"),
        UNLOADED_CHUNK("unloaded-chunk"),
        OUT_OF_WORLD("out-of-world"),
        OPEN_SKY("open-sky"),
        RENDER_BOUNDARY("render-boundary"),
        BLOCK_LIMIT("block-limit");

        private final String label;

        CameraRegionResult(String label) {
            this.label = label;
        }
    }

    public void onBlockOcclusionChanged(BlockPos pos, boolean becameOpaque) {
        int sectionX = pos.getX() >> 4;
        int sectionY = pos.getY() >> 4;
        int sectionZ = pos.getZ() >> 4;
        if (sectionX == (this.cachedCameraBlockX >> 4)
                && sectionY == (this.cachedCameraBlockY >> 4)
                && sectionZ == (this.cachedCameraBlockZ >> 4)) {
            this.cameraDirectionsDirty = true;
        }
        long block = packBlock(pos.getX(), pos.getY(), pos.getZ());
        boolean affectsCameraRegion = becameOpaque && this.cachedCameraRegionBlocks.contains(block);
        for (int direction = 0; direction < GraphDirection.COUNT && !affectsCameraRegion; direction++) {
            long adjacent = packBlock(
                    pos.getX() + GraphDirection.x(direction),
                    pos.getY() + GraphDirection.y(direction),
                    pos.getZ() + GraphDirection.z(direction));
            affectsCameraRegion = this.cachedCameraRegionBlocks.contains(adjacent);
        }
        if (affectsCameraRegion) {
            this.cameraRegionDirty = true;
        }
    }

    @Override
    protected boolean isSectionVisuallyEmpty(int x, int y, int z) {
        Chunk chunk = this.world.getChunk(x, z);
        if (chunk.isEmpty()) {
            return true;
        }
        var array = chunk.getBlockStorageArray();
        if (y < 0 || y >= array.length) {
            return true;
        }
        return array[y] == Chunk.NULL_BLOCK_STORAGE || array[y].isEmpty();
    }

    @Override
    protected @Nullable ChunkBuilderTask<ChunkBuildOutput> createRebuildTask(RenderSection render, int frame) {
        ChunkRenderContext context = WorldSlice.prepare(this.world, new SectionPos(render.getChunkX(), render.getChunkY(), render.getChunkZ()), this.sectionCache);

        if (context == null) {
            return null;
        }

        return new ChunkBuilderMeshingTask(render, context, frame, this.cameraPosition);
    }

    @Override
    protected boolean allowImportantRebuilds() {
        return !CeleritasVintage.options().performance.alwaysDeferChunkUpdates;
    }

    public void refreshTerrain() {
        this.sectionCache.clear();
        this.cameraDirectionsDirty = true;
        this.cameraRegionDirty = true;
        this.scheduleRebuildAll();
    }

    @Override
    protected void scheduleSectionForRebuild(int x, int y, int z, boolean important) {
        this.sectionCache.invalidate(x, y, z);
        super.scheduleSectionForRebuild(x, y, z, important);
    }

    @Override
    public void updateChunks(boolean updateImmediately) {
        this.sectionCache.cleanup();
        super.updateChunks(updateImmediately);
    }

    /**
     * This ridiculous workaround is needed because some mods rely on side effects of calling getRenderBoundingBox
     * to initialize tile entity state. It can be removed if we start using getRenderBoundingBox for TE rendering
     * again.
     */
    @SuppressWarnings("unchecked")
    private static void retrieveBBForList(List<?> blockEntities) {
        if (!blockEntities.isEmpty()) {
            for (var be : (List<TileEntity>)blockEntities) {
                be.getRenderBoundingBox();
            }
        }
    }

    @Override
    protected boolean updateSectionInfo(RenderSection render, @Nullable BuiltRenderSectionData info) {
        if (info instanceof MinecraftBuiltRenderSectionData<?,?> mcData) {
            retrieveBBForList(mcData.culledBlockEntities);
            retrieveBBForList(mcData.globalBlockEntities);
        }
        return super.updateSectionInfo(render, info);
    }

    @Override
    protected @Nullable SectionTicker createSectionTicker() {
        return new GenericSectionSpriteTicker<>(SpriteUtil::markSpriteActive);
    }

    private static class ChunkRenderer extends DefaultChunkRenderer {
        private static final Object SHADOW_VIEW = new Object();

        private final DynamicLightShaderComponent.Factory dynamicLights;

        public ChunkRenderer(RenderDevice device, RenderPassConfiguration<?> renderPassConfiguration) {
            super(device, renderPassConfiguration);
            boolean supportsUniformBuffers = !this.enableLegacyGLPatches;
            int vertexUniformComponents = supportsUniformBuffers
                    ? GL11.glGetInteger(GL20C.GL_MAX_VERTEX_UNIFORM_COMPONENTS) : 0;
            this.dynamicLights = new DynamicLightShaderComponent.Factory(supportsUniformBuffers, vertexUniformComponents);
            DynamicLighting.setLightCapacity(this.dynamicLights.getLightLimit());
        }

        @Override
        public void delete(CommandList commandList) {
            this.dynamicLights.delete();
            super.delete(commandList);
        }

        @Override
        protected List<ChunkShaderComponent.Factory<?>> getShaderComponents() {
            var components = super.getShaderComponents();
            if (DynamicLighting.frame().getLightCount() != 0 && DynamicLighting.isEnabled()
                    && !ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
                components.add(this.dynamicLights);
            }
            return components;
        }

        @Override
        public void render(ChunkRenderMatrices matrices, CommandList commandList,
                           ChunkRenderListIterable renderLists, TerrainRenderPass pass,
                           CameraTransform occlusionCamera, CameraTransform camera) {
            if (!renderLists.hasPass(pass)) return;
            boolean shadow = ShadowRenderingState.areShadowsCurrentlyBeingRendered();
            GpuProfiler.Section section;
            if (pass.isReverseOrder()) {
                section = shadow ? GpuProfiler.Section.SHADOW_TERRAIN_TRANSLUCENT : GpuProfiler.Section.TERRAIN_TRANSLUCENT;
            } else if (pass.supportsFragmentDiscard()) {
                section = shadow ? GpuProfiler.Section.SHADOW_TERRAIN_CUTOUT : GpuProfiler.Section.TERRAIN_CUTOUT;
            } else {
                section = shadow ? GpuProfiler.Section.SHADOW_TERRAIN_SOLID : GpuProfiler.Section.TERRAIN_SOLID;
            }
            GpuProfiler.start(section);
            try {
                super.render(matrices, commandList, renderLists, pass, occlusionCamera, camera);
            } finally {
                this.dynamicLights.restoreState();
                GpuProfiler.finish(section);
            }
        }

        @Override
        public boolean useBlockFaceCulling(){
            return CeleritasVintage.options().performance.useBlockFaceCulling
                    && !ShadowRenderingState.areShadowsCurrentlyBeingRendered();
        }

        @Override
        protected Object getRenderView() {
            return ShadowRenderingState.areShadowsCurrentlyBeingRendered() ? SHADOW_VIEW : DEFAULT_VIEW;
        }

        @Override
        protected boolean useOptimizedTerrainBatching() {
            return CeleritasVintage.options().advanced.useOptimizedTerrainBatching;
        }

        @Override
        protected void recordTerrainSubmission(TerrainRenderPass pass, int elementCount,
                                               ChunkRenderList renderList, SectionRenderDataStorage storage) {
            if (!GpuProfiler.isProfiling()) {
                return;
            }
            boolean shadow = ShadowRenderingState.areShadowsCurrentlyBeingRendered();
            GpuProfiler.Counter counter;
            if (pass.isReverseOrder()) {
                counter = shadow ? GpuProfiler.Counter.SHADOW_TRANSLUCENT_TRIANGLES : GpuProfiler.Counter.TERRAIN_TRANSLUCENT_TRIANGLES;
            } else if (pass.supportsFragmentDiscard()) {
                counter = shadow ? GpuProfiler.Counter.SHADOW_CUTOUT_TRIANGLES : GpuProfiler.Counter.TERRAIN_CUTOUT_TRIANGLES;
            } else {
                counter = shadow ? GpuProfiler.Counter.SHADOW_SOLID_TRIANGLES : GpuProfiler.Counter.TERRAIN_SOLID_TRIANGLES;
            }
            GpuProfiler.add(counter, elementCount / 3);
            if (shadow) {
                var renderer = CeleritasWorldRenderer.instanceNullable();
                if (renderer == null) {
                    GpuProfiler.add(GpuProfiler.Counter.SHADOW_OTHER_TRIANGLES, elementCount / 3);
                    return;
                }
                var manager = renderer.getRenderSectionManager();
                int[] totals = new int[4];
                var strategy = pass.isSorted() ? SectionRenderDataUnsafe.Strategy.FULL : SectionRenderDataUnsafe.Strategy.COMPACT;
                var region = renderList.getRegion();
                byte[] sections = renderList.getSectionsWithGeometry();
                for (int i = 0; i < renderList.getSectionsWithGeometryCount(); i++) {
                    int section = sections[i] & 0xFF;
                    long pointer = storage.getDataPointer(section);
                    int elements = 0;
                    for (int facing = 0; facing < ModelQuadFacing.COUNT; facing++) {
                        elements += strategy.getElementCount(pointer, facing, storage.getPrimitiveType());
                    }
                    if (elements == 0) continue;
                    var bucket = manager.shadowCoverageCounter(region.getChunkX() + LocalSectionIndex.unpackX(section),
                            region.getChunkY() + LocalSectionIndex.unpackY(section),
                            region.getChunkZ() + LocalSectionIndex.unpackZ(section));
                    totals[bucket.ordinal() - GpuProfiler.Counter.SHADOW_CAMERA_SECTION_TRIANGLES.ordinal()] += elements / 3;
                }
                if (totals[0] + totals[1] + totals[2] + totals[3] != elementCount / 3) {
                    GpuProfiler.count(GpuProfiler.Counter.SHADOW_COVERAGE_MISMATCHES);
                    GpuProfiler.add(GpuProfiler.Counter.SHADOW_OTHER_TRIANGLES, elementCount / 3);
                } else {
                    GpuProfiler.add(GpuProfiler.Counter.SHADOW_CAMERA_SECTION_TRIANGLES, totals[0]);
                    GpuProfiler.add(GpuProfiler.Counter.SHADOW_VOXEL_ONLY_TRIANGLES, totals[1]);
                    GpuProfiler.add(GpuProfiler.Counter.SHADOW_EXTRA_CASTER_TRIANGLES, totals[2]);
                    GpuProfiler.add(GpuProfiler.Counter.SHADOW_OTHER_TRIANGLES, totals[3]);
                }
            }
        }

        @Override
        protected void configureShaderInterface(ChunkShaderInterface shader) {
            shader.setTextureSlot(ChunkShaderTextureSlot.BLOCK, 0);
            shader.setTextureSlot(ChunkShaderTextureSlot.LIGHT, 1);
        }
    }
}
