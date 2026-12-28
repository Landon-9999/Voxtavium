package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.DestroyBlockProgress;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.entity.Entity;
import net.minecraft.network.play.server.SPacketChunkData;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityMobSpawner;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.world.World;
import net.minecraftforge.client.MinecraftForgeClient;
import org.embeddedt.embeddium.impl.gl.device.CommandList;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.embeddedt.embeddium.impl.render.chunk.ChunkRenderMatrices;
import org.embeddedt.embeddium.impl.render.chunk.shader.ChunkShaderFogComponent;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.joml.Matrix4f;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.core.rfb.state.BatchGlState;
import org.taumc.celeritas.impl.gui.SodiumGameOptions.LeafFaceCullingMode;
import org.taumc.celeritas.impl.render.entity.EntityShadowBatch;
import org.taumc.celeritas.impl.render.light.DynamicLighting;
import org.taumc.celeritas.mixin.core.terrain.ActiveRenderInfoAccessor;

import java.util.*;

/**
 * Provides an extension to vanilla's {@link net.minecraft.client.renderer.RenderGlobal}.
 */
public class CeleritasWorldRenderer extends SimpleWorldRenderer<WorldClient, VintageRenderSectionManager, BlockRenderLayer, TileEntity, CeleritasWorldRenderer.TileEntityRenderContext>  {
    public record TileEntityRenderContext(Map<Integer, DestroyBlockProgress> damagedBlocks, float partialTicks,
                                          Runnable prepareRenderState, Runnable forcePrepareRenderState,
                                          boolean lightOnlyShadows, ICamera camera) {}
    private int visibleBlockEntityCount;
    private EmissiveTextures.TerrainUsage terrainProbe;
    private final EntityShadowBatch entityShadowBatch = new EntityShadowBatch();

    public EntityShadowBatch getEntityShadowBatch() {
        return this.entityShadowBatch;
    }

    /**
     * @return The CeleritasWorldRenderer based on the current dimension
     */
    public static CeleritasWorldRenderer instance() {
        return SimpleWorldRenderer.Provider.getWorldRenderer(Minecraft.getMinecraft().renderGlobal);
    }

    /**
     * @return The CeleritasWorldRenderer based on the current dimension, or null if none is attached
     */
    public static CeleritasWorldRenderer instanceNullable() {
        return SimpleWorldRenderer.Provider.getWorldRendererNullable(Minecraft.getMinecraft().renderGlobal);
    }

    public static void reloadResources(IResourceManager resources, Runnable reload) {
        Minecraft client = Minecraft.getMinecraft();
        if (client.world == null || client.renderGlobal == null || client.getResourceManager() != resources) {
            reload.run();
            return;
        }
        var renderer = instanceNullable();
        if (renderer == null || renderer.renderSectionManager == null) {
            reload.run();
            return;
        }
        renderer.releaseTerrain();
        try {
            reload.run();
        } finally {
            if (renderer.renderSectionManager == null && renderer.world != null) {
                renderer.reloadTerrain();
            }
        }
    }

    public void releaseTerrain() {
        if (this.renderSectionManager == null) return;
        RenderDevice.enterManagedCode();
        try {
            this.prepareForReload();
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    public void reloadTerrain() {
        RenderDevice.enterManagedCode();
        try {
            this.reload();
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    @Override
    public int getMinimumBuildHeight() {
        return 0;
    }

    @Override
    public int getMaximumBuildHeight() {
        return this.world.getHeight();
    }

    @Override
    public int getEffectiveRenderDistance() {
        return Minecraft.getMinecraft().gameSettings.renderDistanceChunks;
    }

    @Override
    protected ChunkRenderMatrices createChunkRenderMatrices() {
        if (ShadowRenderingState.areShadowsCurrentlyBeingRendered()
                && CommonShadowRenderer.PROJECTION != null
                && CommonShadowRenderer.MODELVIEW != null) {
            return new ChunkRenderMatrices(CommonShadowRenderer.PROJECTION, CommonShadowRenderer.MODELVIEW);
        }

        return new ChunkRenderMatrices(ActiveRenderInfoAccessor.getProjectionMatrix(), ActiveRenderInfoAccessor.getModelViewMatrix());
    }

    @Override
    protected VintageRenderSectionManager createRenderSectionManager(CommandList commandList) {
        var type = chooseVertexType();
        this.terrainProbe = type instanceof EmissiveChunkVertex ? null : EmissiveTextures.terrainUsage();
        return VintageRenderSectionManager.create(type, this.world, this.getEffectiveRenderDistance(), commandList);
    }

    public void checkTerrainEmissives() {
        if (this.terrainProbe != null && this.terrainProbe.used()) {
            this.terrainProbe = null;
            if (chooseVertexType() instanceof EmissiveChunkVertex) this.reload();
        }
    }

    public boolean canReuseTerrainForShaderReload() {
        return this.renderSectionManager != null
                && this.getRenderPassConfiguration().defaultSolidMaterial().pass.vertexType() == chooseVertexType();
    }

    /**
     * Performs a render pass for the given {@link BlockRenderLayer} and draws all visible chunks in it.
     */
    public void drawChunkLayer(BlockRenderLayer renderLayer, double x, double y, double z) {
        GpuProfiler.Section section = CommonShadowRenderer.ACTIVE
                ? GpuProfiler.Section.SHADOW_TERRAIN
                : GpuProfiler.Section.TERRAIN;
        GpuProfiler.start(section);
        try {
            super.drawChunkLayer(renderLayer, x, y, z);
        } finally {
            GpuProfiler.finish(section);
        }

        GlStateManager.resetColor();
    }

    public static CameraState captureCameraState(float ticks) {
        Entity viewEntity = Objects.requireNonNull(Minecraft.getMinecraft().getRenderViewEntity(), "Client must have view entity");

        double x = viewEntity.lastTickPosX + (viewEntity.posX - viewEntity.lastTickPosX) * ticks;
        double y = viewEntity.lastTickPosY + (viewEntity.posY - viewEntity.lastTickPosY) * ticks + (double) viewEntity.getEyeHeight();
        double z = viewEntity.lastTickPosZ + (viewEntity.posZ - viewEntity.lastTickPosZ) * ticks;

        float pitch = viewEntity.rotationPitch;
        float yaw = viewEntity.rotationYaw;
        float fogDistance = ChunkShaderFogComponent.FOG_SERVICE.getFogCutoff();

        return new CameraState(x, y, z, pitch, yaw, fogDistance);
    }


    @Override
    protected int renderBlockEntityList(List<TileEntity> list, TileEntityRenderContext tileEntityRenderContext) {
        int pass = MinecraftForgeClient.getRenderPass();
        float partialTicks = tileEntityRenderContext.partialTicks;
        int rendered = 0;
        boolean reuseDispatcherLightmap = CeleritasVintage.options().advanced.useBlockEntityOptimizations
                && !CeleritasShadersApi.getInstance().isShaderPackInUse();

        for (int index = 0, count = list.size(); index < count; index++) {
            TileEntity tileEntity = list.get(index);
            if (TileEntityRenderToggle.isDisabled(tileEntity))
                continue;
            if(!tileEntity.shouldRenderInPass(pass))
                continue;
            boolean shadowPass = ShadowRenderingState.areShadowsCurrentlyBeingRendered();
            if (shadowPass && tileEntity.getClass() == TileEntityMobSpawner.class
                    && CeleritasVintage.options().advanced.useSpawnerPreviewOptimizations) {
                continue;
            }

            try {
                if (!shadowPass && tileEntity.getClass() == TileEntityMobSpawner.class
                        && CeleritasVintage.options().advanced.useSpawnerPreviewOptimizations
                        && !SpawnerPreviewVisibility.isVisible(tileEntity,
                                CeleritasVintage.options().advanced.spawnerPreviewDistance)) {
                    continue;
                }
                if (!shadowPass && CeleritasVintage.options().advanced.useBlockEntityOptimizations
                        && tileEntityRenderContext.camera != null) {
                    AxisAlignedBB bounds = tileEntity.getRenderBoundingBox();
                    if (bounds != null && Double.isFinite(bounds.minX) && Double.isFinite(bounds.minY)
                            && Double.isFinite(bounds.minZ) && Double.isFinite(bounds.maxX)
                            && Double.isFinite(bounds.maxY) && Double.isFinite(bounds.maxZ)
                            && !tileEntityRenderContext.camera.isBoundingBoxInFrustum(bounds)) {
                        continue;
                    }
                }
                if (tileEntityRenderContext.lightOnlyShadows) {
                    World blockEntityWorld = tileEntity.getWorld();
                    BlockPos pos = tileEntity.getPos();
                    if (blockEntityWorld == null || pos == null
                            || blockEntityWorld.getBlockState(pos).getLightValue(blockEntityWorld, pos) <= 0) {
                        continue;
                    }
                }
                tileEntityRenderContext.prepareRenderState.run();
                if (!reuseDispatcherLightmap || tileEntity.hasFastRenderer()
                        || tileEntity.getWorld() != TileEntityRendererDispatcher.instance.world) {
                    this.prepareBlockEntityLightmapCoordinates(tileEntity);
                }
                BlockEntityLighting.render(tileEntity, partialTicks, reuseDispatcherLightmap && !shadowPass);
                if (GpuProfiler.isProfiling()) {
                    GpuProfiler.Counter counter = shadowPass
                            ? GpuProfiler.Counter.SHADOW_BLOCK_ENTITIES
                            : GpuProfiler.Counter.BLOCK_ENTITIES;
                    if (GpuProfiler.areIdCountersEnabled()) {
                        ResourceLocation id = TileEntity.getKey(tileEntity.getClass());
                        GpuProfiler.count(counter, id == null ? tileEntity.getClass().getName() : id.toString());
                    } else {
                        GpuProfiler.count(counter);
                    }
                }
                rendered++;
            } catch(RuntimeException e) {
                if(tileEntity.isInvalid()) {
                    CeleritasVintage.logger().error("Suppressing crash from invalid tile entity", e);
                } else {
                    throw e;
                }
            }
        }

        return rendered;
    }

    @Override
    public int renderBlockEntities(TileEntityRenderContext tileEntityRenderContext) {
        int pass = MinecraftForgeClient.getRenderPass();
        TileEntityRendererDispatcher.instance.preDrawBatch();
        var state = BatchGlState.current();
        if (state != null) state.setStandardLights(false);
        int rendered;
        try {
            rendered = super.renderBlockEntities(tileEntityRenderContext);
        } finally {
            if (state != null) state.setStandardLights(false);
        }
        tileEntityRenderContext.forcePrepareRenderState.run();
        TileEntityRendererDispatcher.instance.drawBatch(pass);
        if (ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
            this.visibleBlockEntityCount += rendered;
        }
        return rendered;
    }

    public void resetVisibleBlockEntityCount() {
        this.visibleBlockEntityCount = 0;
    }

    public int getVisibleBlockEntityCount() {
        return this.visibleBlockEntityCount;
    }

    private static final int NEARBY_CHANGE_RADIUS = 16;
    private SPacketChunkData chunkUpdate;

    public SPacketChunkData swapChunkUpdate(SPacketChunkData packet) {
        var previous = this.chunkUpdate;
        this.chunkUpdate = packet;
        return previous;
    }

    public boolean isNearbyBlockChange(BlockPos pos) {
        var viewport = this.currentViewport;
        if (viewport == null || CeleritasVintage.options().performance.alwaysDeferChunkUpdates) return false;
        var camera = viewport.getBlockCoord();
        return pos.distanceSq(camera.x(), camera.y(), camera.z()) < NEARBY_CHANGE_RADIUS * NEARBY_CHANGE_RADIUS;
    }

    public void scheduleBlockRange(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean important) {
        var manager = this.renderSectionManager;
        if (manager == null) return;
        if (!Minecraft.getMinecraft().isCallingFromMinecraftThread()) {
            manager.scheduleAsyncTask(() -> this.scheduleChangedBlocks(manager, minX, minY, minZ, maxX, maxY, maxZ, important, true));
            return;
        }
        var packet = this.chunkUpdate;
        if (packet != null && minX == packet.getChunkX() << 4 && minZ == packet.getChunkZ() << 4
                && maxX == minX + 15 && maxZ == minZ + 15 && minY == 0 && maxY == 256) {
            if (!packet.isFullChunk()) {
                int mask = packet.getExtractedSize() & 0xffff;
                while (mask != 0) {
                    int first = Integer.numberOfTrailingZeros(mask);
                    int end = first + Integer.numberOfTrailingZeros(~(mask >>> first));
                    this.scheduleChangedBlocks(manager, minX, first << 4, minZ, maxX, (end << 4) - 1, maxZ, important, true);
                    mask &= -1 << end;
                }
                return;
            }
            this.scheduleChangedBlocks(manager, minX, minY, minZ, maxX, maxY, maxZ, important, false);
            return;
        }
        this.scheduleChangedBlocks(manager, minX, minY, minZ, maxX, maxY, maxZ, important, true);
    }

    private void scheduleChangedBlocks(VintageRenderSectionManager manager, int minX, int minY, int minZ,
                                       int maxX, int maxY, int maxZ, boolean important, boolean prioritizeNearby) {
        manager.onBlockRangeChanged(minX, minY, minZ, maxX, maxY, maxZ);
        var options = CeleritasVintage.options().performance;
        int border = options.leafFaceCullingMode == LeafFaceCullingMode.SMART ? 2 : 1;
        var viewport = this.currentViewport;
        var camera = !prioritizeNearby || important || options.alwaysDeferChunkUpdates || viewport == null
                ? null : viewport.getBlockCoord();
        int firstY = Math.max(0, (minY - border) >> 4);
        int lastY = Math.min(15, (maxY + border) >> 4);
        for (int x = (minX - border) >> 4; x <= (maxX + border) >> 4; x++) {
            double dx = camera == null ? 0 : distanceToChanges(camera.x(), x, minX, maxX, border);
            for (int z = (minZ - border) >> 4; z <= (maxZ + border) >> 4; z++) {
                double horizontal = camera == null ? 0 : dx + distanceToChanges(camera.z(), z, minZ, maxZ, border);
                for (int y = firstY; y <= lastY; y++) {
                    boolean nearby = camera != null && horizontal + distanceToChanges(camera.y(), y, minY, maxY, border)
                            < NEARBY_CHANGE_RADIUS * NEARBY_CHANGE_RADIUS;
                    manager.scheduleRebuild(x, y, z, important || nearby);
                }
            }
        }
    }

    private static double distanceToChanges(int camera, int section, int min, int max, int border) {
        int start = Math.max(min, (section << 4) - border);
        int end = Math.min(max, (section << 4) + 15 + border);
        double distance = Math.max(0, Math.max(start - camera, camera - end));
        return distance * distance;
    }

    public void onBlockOcclusionChanged(BlockPos pos, boolean becameOpaque) {
        var manager = this.renderSectionManager;
        if (manager != null) manager.onBlockOcclusionChanged(pos, becameOpaque);
    }

    private void prepareBlockEntityLightmapCoordinates(TileEntity tileEntity) {
        if (tileEntity == null || tileEntity.getWorld() == null || tileEntity.getPos() == null) {
            return;
        }

        BlockPos pos = tileEntity.getPos();
        if (!tileEntity.getWorld().isBlockLoaded(pos, false)) {
            return;
        }

        int packedLight = tileEntity.getWorld().getCombinedLight(pos, 0);
        packedLight = DynamicLighting.getCombinedLight(tileEntity.getWorld(),
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, packedLight);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
                (float) (packedLight & 0xFFFF),
                (float) (packedLight >> 16));
    }

    /**
     * Returns whether or not the entity intersects with any visible chunks in the graph.
     * @return True if the entity is visible, otherwise false
     */
    public boolean isEntityVisible(Entity entity) {
        if (this.renderSectionManager == null || !CeleritasVintage.options().performance.useEntityCulling
                || this.renderSectionManager.isInShadowPass()) {
            return true;
        }

        //? if <1.21.2
        AxisAlignedBB box = entity.getRenderBoundingBox();
        //? if >=1.21.2
        /*AABB box = renderer.getBoundingBoxForCulling(entity);*/

        return this.isBoxVisible(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)
                || entity.isGlowing() || entity.getAlwaysRenderNameTagForRender();
    }

    public Viewport getParticleCullingViewport() {
        if (this.renderSectionManager == null
                || this.currentViewport == null
                || this.renderSectionManager.isInShadowPass()) {
            return null;
        }

        if (this.currentViewport.getFrustum() instanceof org.taumc.celeritas.impl.render.frustum.JomlFrustumAdapter adapter) {
            return adapter.getParticleViewport();
        }
        return this.currentViewport;
    }

    private ChunkVertexType chooseVertexType() {
        boolean compact = CeleritasVintage.options().performance.useCompactVertexFormat;
        boolean extended = WorldRenderingSettings.INSTANCE.shouldUseExtendedVertexFormat();
        var usage = EmissiveTextures.terrainUsage();
        if (!extended && usage != null && usage.used()) {
            return compact ? EmissiveChunkVertex.COMPACT : EmissiveChunkVertex.VANILLA_LIKE;
        }
        return ChunkMeshFormats.select(compact, extended);
    }
}
