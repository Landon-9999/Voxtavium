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
import it.unimi.dsi.fastutil.longs.LongArrayList;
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
    private static final int CAMERA_REGION_BLOCK_LIMIT = 8192;
    private static final int CAMERA_REGION_CHECK_LIMIT = 16384;
    private static final int CAMERA_REGION_EXPENSIVE_CHECKS = 4096;
    private static final long CAMERA_REGION_RETRY_NANOS = TimeUnit.MILLISECONDS.toNanos(100);
    private final WorldClient world;
    private final int cameraRegionRenderRadius;
    @Getter
    private final ClonedChunkSectionCache sectionCache;
    private int cachedCameraBlockX = Integer.MIN_VALUE;
    private int cachedCameraBlockY = Integer.MIN_VALUE;
    private int cachedCameraBlockZ = Integer.MIN_VALUE;
    private int cachedCameraDirections = GraphDirectionSet.ALL;
    private boolean cameraDirectionsDirty = true;
    private final LongOpenHashSet cachedCameraRegionBlocks = new LongOpenHashSet();
    private final LongArrayList cachedCameraRegionSections = new LongArrayList();
    private final LongOpenHashSet cameraRegionOcclusionSections = new LongOpenHashSet();
    private final LongArrayFIFOQueue cameraRegionQueue = new LongArrayFIFOQueue();
    private boolean cameraRegionDirty = true;
    private boolean cameraRegionRetryPending;
    private long cameraRegionLastScanNanos;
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
            if (this.cameraRegionLastBlockChecks >= CAMERA_REGION_EXPENSIVE_CHECKS
                    && startNanos - this.cameraRegionLastScanNanos < CAMERA_REGION_RETRY_NANOS) {
                this.cameraRegionDirty = true;
                this.cameraRegionRetryPending = true;
                return null;
            }

            this.cameraRegionRetryPending = false;
            this.cachedCameraRegionBlocks.clear();
            this.cachedCameraRegionSections.clear();
            this.cameraRegionOcclusionSections.clear();
            this.cameraRegionQueue.clear();
            CameraRegionResult result = this.computeCameraRegion(
                    cameraBlock.x(), cameraBlock.y(), cameraBlock.z());
            this.cameraRegionDirty = false;
            this.cameraRegionLastScanNanos = System.nanoTime();
            this.recordCameraRegionResult(result, this.cameraRegionLastScanNanos - startNanos);
        }

        return this.cameraRegionLastResult == CameraRegionResult.COMPLETE ? this.cameraRegionOcclusionSections : null;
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
        LongArrayFIFOQueue queue = this.cameraRegionQueue;
        long start = packBlock(blockX, blockY, blockZ);

        blocks.add(start);
        this.trackCameraRegionSection(blockX >> 4, blockY >> 4, blockZ >> 4);
        this.cameraRegionCurrentBlockChecks = 1;
        CameraRegionResult boundary = this.getCameraRegionBoundary(loadedChunks, blockX, blockY, blockZ);
        if (boundary != null) {
            return boundary;
        }
        queue.enqueue(start);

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

                if (this.cameraRegionCurrentBlockChecks >= CAMERA_REGION_CHECK_LIMIT) {
                    return CameraRegionResult.BLOCK_LIMIT;
                }
                this.cameraRegionCurrentBlockChecks++;
                if ((x >> 4) != (adjacentX >> 4) || (y >> 4) != (adjacentY >> 4) || (z >> 4) != (adjacentZ >> 4)) {
                    this.trackCameraRegionSection(adjacentX >> 4, adjacentY >> 4, adjacentZ >> 4);
                }
                boundary = this.getCameraRegionBoundary(loadedChunks, adjacentX, adjacentY, adjacentZ);
                if (boundary == CameraRegionResult.OPAQUE) {
                    continue;
                }
                if (boundary != null) {
                    return boundary;
                }
                if (this.isOutsideCameraRegionBounds(adjacentX, adjacentZ)) {
                    return CameraRegionResult.RENDER_BOUNDARY;
                }

                blocks.add(adjacent);
                if (blocks.size() >= CAMERA_REGION_BLOCK_LIMIT) {
                    return CameraRegionResult.BLOCK_LIMIT;
                }
                queue.enqueue(adjacent);
            }
        }

        return CameraRegionResult.COMPLETE;
    }

    private void trackCameraRegionSection(int x, int y, int z) {
        if (this.cameraRegionOcclusionSections.add(PositionUtil.packSection(x, y, z))) {
            this.cachedCameraRegionSections.add(PositionUtil.packBlock(x, y, z));
        }
    }

    private boolean isOutsideCameraRegionBounds(int blockX, int blockZ) {
        long deltaX = blockX - (long) this.cachedCameraBlockX;
        long deltaZ = blockZ - (long) this.cachedCameraBlockZ;
        long radius = this.cameraRegionRenderRadius;
        return deltaX * deltaX + deltaZ * deltaZ >= radius * radius;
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

    private @Nullable CameraRegionResult getCameraRegionBoundary(Long2ObjectMap<Chunk> loadedChunks, int blockX, int blockY, int blockZ) {
        if (blockY < 0) {
            return CameraRegionResult.OPAQUE;
        }
        if (blockY >= 256) {
            return CameraRegionResult.OUT_OF_WORLD;
        }

        Chunk chunk = loadedChunks.get(PositionUtil.packChunk(blockX >> 4, blockZ >> 4));
        if (chunk == null) {
            return CameraRegionResult.UNLOADED_CHUNK;
        }

        ExtendedBlockStorage section = chunk.getBlockStorageArray()[blockY >> 4];
        if (section != Chunk.NULL_BLOCK_STORAGE && !section.isEmpty()
                && section.get(blockX & 15, blockY & 15, blockZ & 15).isOpaqueCube()) {
            return CameraRegionResult.OPAQUE;
        }
        if (this.world.provider.hasSkyLight() && blockY >= chunk.getHeightValue(blockX & 15, blockZ & 15)) {
            return CameraRegionResult.OPEN_SKY;
        }
        return null;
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
        OPAQUE("camera-blocked"),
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
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) {
            this.scheduleAsyncTask(() -> this.invalidateCameraBlock(x, y, z, becameOpaque));
            return;
        }
        this.invalidateCameraBlock(x, y, z, becameOpaque);
    }

    private void invalidateCameraBlock(int x, int y, int z, boolean becameOpaque) {
        boolean directions = !this.cameraDirectionsDirty && this.isCameraSection(x >> 4, y >> 4, z >> 4);
        boolean region = !this.cameraRegionDirty
                && this.cameraRegionOcclusionSections.contains(PositionUtil.packSection(x >> 4, y >> 4, z >> 4))
                && this.touchesCameraRegion(x, y, z, becameOpaque);
        this.invalidateCameraOcclusion(directions, region);
    }

    private boolean touchesCameraRegion(int x, int y, int z, boolean becameOpaque) {
        if ((becameOpaque || this.cameraRegionLastResult != CameraRegionResult.COMPLETE)
                && this.cachedCameraRegionBlocks.contains(packBlock(x, y, z))) {
            return true;
        }
        for (int direction = 0; direction < GraphDirection.COUNT; direction++) {
            long adjacent = packBlock(x + GraphDirection.x(direction), y + GraphDirection.y(direction), z + GraphDirection.z(direction));
            if (this.cachedCameraRegionBlocks.contains(adjacent)) {
                return true;
            }
        }
        return false;
    }

    void onBlockRangeChanged(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        this.invalidateCameraRange(minX >> 4, minY >> 4, minZ >> 4, maxX >> 4, maxY >> 4, maxZ >> 4);
    }

    private void invalidateCameraRange(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        if (this.cameraDirectionsDirty && this.cameraRegionDirty) {
            return;
        }
        if (minX == maxX && minY == maxY && minZ == maxZ) {
            this.invalidateCameraSection(minX, minY, minZ);
            return;
        }

        int cameraX = this.cachedCameraBlockX >> 4, cameraY = this.cachedCameraBlockY >> 4, cameraZ = this.cachedCameraBlockZ >> 4;
        boolean directions = !this.cameraDirectionsDirty
                && cameraX >= minX && cameraX <= maxX && cameraY >= minY && cameraY <= maxY && cameraZ >= minZ && cameraZ <= maxZ;
        if (!this.cameraRegionDirty) {
            for (int i = 0; i < this.cachedCameraRegionSections.size(); i++) {
                long section = this.cachedCameraRegionSections.getLong(i);
                int x = PositionUtil.unpackBlockX(section), y = PositionUtil.unpackBlockY(section), z = PositionUtil.unpackBlockZ(section);
                if (x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ) {
                    this.invalidateCameraOcclusion(directions, true);
                    return;
                }
            }
        }
        this.invalidateCameraOcclusion(directions, false);
    }

    private boolean isCameraSection(int x, int y, int z) {
        return x == (this.cachedCameraBlockX >> 4) && y == (this.cachedCameraBlockY >> 4) && z == (this.cachedCameraBlockZ >> 4);
    }

    private void invalidateCameraSection(int x, int y, int z) {
        this.invalidateCameraOcclusion(!this.cameraDirectionsDirty && this.isCameraSection(x, y, z),
                !this.cameraRegionDirty && this.cameraRegionOcclusionSections.contains(PositionUtil.packSection(x, y, z)));
    }

    private void invalidateCameraOcclusion(boolean directions, boolean region) {
        if (directions || region) {
            this.cameraDirectionsDirty |= directions;
            this.cameraRegionDirty |= region;
            this.markGraphDirty();
        }
    }

    @Override
    public void onSectionAdded(int x, int y, int z) {
        this.invalidateCameraSection(x, y, z);
        super.onSectionAdded(x, y, z);
    }

    @Override
    public void onSectionRemoved(int x, int y, int z) {
        this.invalidateCameraSection(x, y, z);
        super.onSectionRemoved(x, y, z);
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
        if (this.cameraRegionRetryPending && System.nanoTime() - this.cameraRegionLastScanNanos >= CAMERA_REGION_RETRY_NANOS) {
            this.cameraRegionRetryPending = false;
            this.markGraphDirty();
        }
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
