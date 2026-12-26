package org.taumc.celeritas.mixin.core.terrain;

import com.llamalad7.mixinextras.sugar.Local;
import it.unimi.dsi.fastutil.objects.Object2IntFunction;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.IrisVintage;
import net.irisshaders.iris.pipeline.CommonIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.EntityList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.ClassInheritanceMultiMap;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.World;
import net.minecraftforge.client.MinecraftForgeClient;
import org.embeddedt.embeddium.impl.gl.device.RenderDevice;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.embeddedt.embeddium.impl.render.terrain.SimpleWorldRenderer;
import org.embeddedt.embeddium.impl.render.viewport.ViewportProvider;
import org.embeddedt.embeddium.compat.mc.MinecraftVersionShimService;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.benchmark.BenchmarkRecorder;
import org.taumc.celeritas.impl.compat.trinkets.TrinketsPlayerRenderCompat;
import org.taumc.celeritas.impl.render.entity.EntityGatherer;
import org.taumc.celeritas.impl.render.entity.EntityShadowBatch;
import org.taumc.celeritas.impl.render.light.DynamicLighting;
import org.taumc.celeritas.impl.render.model.SrpModelSupport;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;
import org.taumc.celeritas.impl.render.terrain.LeafFaceCulling;
import org.taumc.celeritas.impl.gui.SodiumGameOptions.LeafFaceCullingMode;
import org.taumc.celeritas.mixin.shaders.accessor.MixinEntityRendererLightmapAccessor;
import org.taumc.celeritas.mixin.shaders.accessor.MixinRenderManagerAccessor;
import org.taumc.celeritas.impl.render.entity.SmoothEntityLight;
import org.joml.Vector3d;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.util.*;

@Mixin(RenderGlobal.class)
public abstract class RenderGlobalMixin implements SimpleWorldRenderer.Provider<CeleritasWorldRenderer> {
    @Unique
    private static final ResourceLocation celeritas$ENDER_DRAGON_ENTITY_ID = new ResourceLocation("minecraft", "ender_dragon");

    @Unique
    private final Object2IntOpenHashMap<ResourceLocation> celeritas$entityShaderIds = new Object2IntOpenHashMap<>();

    @Unique
    private Object2IntFunction<NamespacedId> celeritas$entityIdSource;

    @Unique
    private static final int celeritas$IRIS_ENTITY_ATTRIBUTE_INDEX = 11;

    @Unique
    private boolean celeritas$vanillaEntityFogEnabled;

    @Shadow
    @Final
    private Map<Integer, DestroyBlockProgress> damagedBlocks;

    @Shadow @Final private Minecraft mc;
    @Shadow
    @Final
    private RenderManager renderManager;
    @Shadow
    private int countEntitiesRendered;

    @Shadow
    protected abstract boolean isOutlineActive(Entity entityIn, Entity viewer, ICamera camera);

    @Shadow
    protected abstract void preRenderDamagedBlocks();

    @Shadow
    protected abstract void postRenderDamagedBlocks();

    @Shadow
    private WorldClient world;
    @Shadow
    @Final
    private Set<TileEntity> setTileEntities;
    private CeleritasWorldRenderer renderer;

    @Unique
    private boolean celeritas$blockEntityStatePrepared;

    @Inject(method = "loadRenderers", at = @At("HEAD"))
    private void celeritas$prepareRendererReload(CallbackInfo ci) {
        BenchmarkRecorder.markRendererReload();
        this.celeritas$entityIdSource = null;
        this.celeritas$entityShaderIds.clear();

        RenderDevice.enterManagedCode();

        try {
            this.renderer.prepareForReload();
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    @Redirect(method = "loadRenderers", at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;renderDistanceChunks:I", ordinal = 1))
    private int nullifyBuiltChunkStorage(GameSettings settings) {
        // Do not allow any resources to be allocated
        return 0;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void init(Minecraft minecraft, CallbackInfo ci) {
        this.celeritas$entityShaderIds.defaultReturnValue(Integer.MIN_VALUE);
        this.renderer = new CeleritasWorldRenderer();
    }

    @Override
    public CeleritasWorldRenderer celeritas$getWorldRenderer() {
        return this.renderer;
    }

    @Inject(method = "setWorldAndLoadRenderers", at = @At("RETURN"))
    private void onWorldChanged(WorldClient world, CallbackInfo ci) {
        DynamicLighting.clear();
        this.celeritas$entityGatherer.clear();
        this.celeritas$collectedEntities = null;
        RenderDevice.enterManagedCode();

        try {
            this.renderer.setWorld(world);
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    @Inject(method = {"onEntityAdded", "onEntityRemoved"}, at = @At("RETURN"))
    private void celeritas$invalidateDynamicLightSources(Entity entity, CallbackInfo ci) {
        DynamicLighting.invalidateSources();
    }

    @ModifyArg(method = "notifyBlockUpdate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;markBlocksForUpdate(IIIIIIZ)V"), index = 6)
    private boolean celeritas$prioritizeNearbyBlockChange(boolean important, @Local(argsOnly = true) BlockPos pos) {
        return important || this.renderer.isNearbyBlockChange(pos);
    }

    @Redirect(method = "markBlockRangeForRenderUpdate", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;markBlocksForUpdate(IIIIIIZ)V"))
    private void celeritas$rebuildChangedRange(RenderGlobal instance, int minX, int minY, int minZ,
            int maxX, int maxY, int maxZ, boolean important) {
        this.renderer.scheduleBlockRange(minX + 1, minY + 1, minZ + 1, maxX - 1, maxY - 1, maxZ - 1, important);
    }

    @Inject(method = "notifyBlockUpdate", at = @At("HEAD"))
    private void celeritas$invalidateOnBlockChange(World world, BlockPos pos, IBlockState oldState, IBlockState newState, int flags, CallbackInfo ci) {
        if (CeleritasVintage.options().performance.leafFaceCullingMode == LeafFaceCullingMode.SMART) {
            LeafFaceCulling.rebuildSecondLayer(this.renderer, world, pos, oldState, newState,
                    (flags & 8) != 0 || this.renderer.isNearbyBlockChange(pos));
        }
        if (oldState == null || newState == null) {
            this.renderer.onBlockOcclusionChanged(pos, true);
            return;
        }

        boolean becameOpaque = newState.isOpaqueCube();
        if (oldState.isOpaqueCube() != becameOpaque) {
            this.renderer.onBlockOcclusionChanged(pos, becameOpaque);
        }
    }

    /**
     * @reason Redirect to our renderer
     * @author JellySquid
     */
    @Overwrite
    public int getRenderedChunks() {
        return this.renderer.getVisibleChunkCount();
    }

    /**
     * @reason Redirect the check to our renderer
     * @author JellySquid
     */
    @Overwrite
    public boolean hasNoChunkUpdates() {
        return this.renderer.isTerrainRenderComplete();
    }

    @Unique
    private void celeritas$bindTerrainLightmap() {
        int lightmapTexture = ((MixinEntityRendererLightmapAccessor) this.mc.entityRenderer).celeritas$getLightmapTexture().getGlTextureId();
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL13.glActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.bindTexture(lightmapTexture);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, lightmapTexture);
        GlStateManager.enableTexture2D();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL13.glActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    @Unique
    private void celeritas$bindMainFramebufferForVanillaTerrain() {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (pipeline instanceof CommonIrisRenderingPipeline) {
            ((CommonIrisRenderingPipeline) pipeline).bindDefault();
        } else {
            MinecraftVersionShimService.MINECRAFT_SHIM.bindMainFramebuffer();
        }

        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GL11.glDepthMask(true);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Inject(method = "setDisplayListEntitiesDirty", at = @At("RETURN"))
    private void onTerrainUpdateScheduled(CallbackInfo ci) {
        this.renderer.scheduleTerrainUpdate();
    }

    /**
     * @reason Redirect the chunk layer render passes to our renderer
     * @author JellySquid
     */
    @Overwrite
    public int renderBlockLayer(BlockRenderLayer blockLayerIn, double partialTicks, int pass, Entity entityIn) {
        RenderDevice.enterManagedCode();

        this.celeritas$bindMainFramebufferForVanillaTerrain();

        RenderHelper.disableStandardItemLighting();

        int blockAtlasTexture = this.mc.getTextureMapBlocks().getGlTextureId();
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL13.glActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.bindTexture(blockAtlasTexture);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, blockAtlasTexture);
        GlStateManager.enableTexture2D();

        this.mc.entityRenderer.enableLightmap();
        this.celeritas$bindTerrainLightmap();

        double d3 = entityIn.lastTickPosX + (entityIn.posX - entityIn.lastTickPosX) * partialTicks;
        double d4 = entityIn.lastTickPosY + (entityIn.posY - entityIn.lastTickPosY) * partialTicks;
        double d5 = entityIn.lastTickPosZ + (entityIn.posZ - entityIn.lastTickPosZ) * partialTicks;

        try {
            this.renderer.drawChunkLayer(blockLayerIn, d3, d4, d5);
        } finally {
            RenderDevice.exitManagedCode();
        }

        this.mc.entityRenderer.disableLightmap();

        return 1;
    }

    /**
     * @reason Redirect the terrain setup phase to our renderer
     * @author JellySquid
     */
    @Overwrite
    public void setupTerrain(Entity entity, double tick, ICamera camera, int frame, boolean spectator) {
        if (!ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
            DynamicLighting.prepare(this.world, entity, (float) tick);
        }

        RenderDevice.enterManagedCode();

        try {
            this.renderer.checkTerrainEmissives();
            this.renderer.setupTerrain(((ViewportProvider)camera).sodium$createViewport(), CeleritasWorldRenderer.captureCameraState((float) tick),
                    frame, spectator, false);
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    /**
     * @reason Redirect chunk updates to our renderer
     * @author JellySquid
     */
    @Overwrite
    private void markBlocksForUpdate(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean important) {
        this.renderer.scheduleRebuildForBlockArea(minX, minY, minZ, maxX, maxY, maxZ, important);
    }

    // The following two redirects force light updates to trigger chunk updates and not check vanilla's chunk renderer
    // flags
    @Redirect(method = "updateClouds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/ChunkRenderDispatcher;hasNoFreeRenderBuilders()Z"))
    private boolean alwaysHaveBuilders(ChunkRenderDispatcher instance) {
        return false;
    }

    @Redirect(method = "updateClouds", at = @At(value = "INVOKE", target = "Ljava/util/Set;isEmpty()Z", ordinal = 1))
    private boolean alwaysHaveNoTasks(Set instance) {
        return true;
    }

    @Inject(method = "loadRenderers", at = @At("RETURN"))
    private void onReload(CallbackInfo ci) {
        RenderDevice.enterManagedCode();

        try {
            this.renderer.reload();
        } finally {
            RenderDevice.exitManagedCode();
        }
    }

    @Inject(method = "renderEntities", at = @At("HEAD"))
    private void celeritas$captureVanillaEntityFog(Entity entity, ICamera camera, float partialTicks, CallbackInfo ci) {
        this.celeritas$vanillaEntityFogEnabled = CeleritasVintage.options().advanced.useVanillaEntityFog
                && !CommonShadowRenderer.ACTIVE
                && this.celeritas$getVintageIrisPipeline() == null
                && GlStateManager.fogState.fog.currentState;
    }

    @Inject(method = "renderEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderHelper;enableStandardItemLighting()V", shift = At.Shift.AFTER, ordinal = 1), cancellable = true)
    public void sodium$renderTileEntities(Entity entity, ICamera camera, float partialTicks, CallbackInfo ci) {
        VintageIrisRenderingPipeline irisEntityPipeline = this.celeritas$getVintageIrisPipeline();
        boolean shadowPass = CommonShadowRenderer.ACTIVE;
        boolean renderBlockEntities = !shadowPass
                || irisEntityPipeline != null && irisEntityPipeline.shouldRenderVintageShadowBlockEntities();
        boolean lightOnlyShadows = shadowPass
                && irisEntityPipeline != null
                && irisEntityPipeline.shouldRenderOnlyLightVintageShadowBlockEntities();
        boolean irisBlockEntityRendering = renderBlockEntities
                && irisEntityPipeline != null
                && irisEntityPipeline.beginVintageBlockEntityRendering();
        boolean cacheBlockEntityState = CeleritasVintage.options().advanced.useBlockEntityOptimizations;
        this.celeritas$blockEntityStatePrepared = false;
        Runnable forcePrepareBlockEntityRenderState = () -> {
            this.celeritas$prepareVanillaEntityRenderState(!irisBlockEntityRendering, false, partialTicks);
            if (irisBlockEntityRendering) {
                irisEntityPipeline.updateVintageBlockEntityUniforms();
            }
        };
        Runnable prepareBlockEntityRenderState = () -> {
            if (!cacheBlockEntityState || !this.celeritas$blockEntityStatePrepared) {
                forcePrepareBlockEntityRenderState.run();
                this.celeritas$blockEntityStatePrepared = true;
            } else if (irisBlockEntityRendering) {
                irisEntityPipeline.updateVintageBlockEntityUniforms();
            }
        };
        GpuProfiler.Section gpuSection = shadowPass
                ? GpuProfiler.Section.SHADOW_BLOCK_ENTITIES
                : GpuProfiler.Section.BLOCK_ENTITIES;
        GpuProfiler.start(gpuSection);

        try {
            if (renderBlockEntities) {
                prepareBlockEntityRenderState.run();
                this.renderer.renderBlockEntities(new CeleritasWorldRenderer.TileEntityRenderContext(
                        damagedBlocks, partialTicks, prepareBlockEntityRenderState, forcePrepareBlockEntityRenderState,
                        lightOnlyShadows, camera));
            }
        } finally {
            if (irisBlockEntityRendering) {
                irisEntityPipeline.endVintageBlockEntityRendering();
            }
            this.celeritas$restoreShadowRenderOrigin(entity, partialTicks);
            GpuProfiler.finish(gpuSection);
        }

        /*
         * Normally, setTileEntities will be empty because we suppress vanilla chunk rendering. However, some mods
         * inject a custom renderer into the set. So we render any TE we find in it.
         * https://github.com/pau101/Fairy-Lights/blob/8a92f770d69be6fa164d24d7a023d828249423bb/src/main/java/com/pau101/fairylights/client/ClientProxy.java#L203
         */
        synchronized(this.setTileEntities) {
            if (!this.setTileEntities.isEmpty()) {
                int pass = MinecraftForgeClient.getRenderPass();
                TileEntityRendererDispatcher.instance.preDrawBatch();
                for (var te : this.setTileEntities) {
                    if (te.shouldRenderInPass(pass)) {
                        TileEntityRendererDispatcher.instance.render(te, partialTicks, -1);
                    }
                }
                TileEntityRendererDispatcher.instance.drawBatch(pass);
            }
        }

        if (!shadowPass && !this.damagedBlocks.isEmpty()) {
            this.celeritas$renderDamagedTileEntities(camera, partialTicks);
        }

        this.mc.entityRenderer.disableLightmap();
        this.mc.profiler.endSection();
        ci.cancel();
    }

    @Unique
    private void celeritas$renderDamagedTileEntities(ICamera camera, float partialTicks) {
        int pass = MinecraftForgeClient.getRenderPass();
        boolean prepared = false;
        try {
            for (DestroyBlockProgress progress : this.damagedBlocks.values()) {
                BlockPos pos = progress.getPosition();
                if (!this.world.isBlockLoaded(pos, false)) continue;
                IBlockState state = this.world.getBlockState(pos);
                if (!state.getBlock().hasTileEntity(state)) continue;
                TileEntity tile = this.world.getTileEntity(pos);
                if (tile instanceof TileEntityChest chest) {
                    if (chest.adjacentChestXNeg != null) tile = chest.adjacentChestXNeg;
                    else if (chest.adjacentChestZNeg != null) tile = chest.adjacentChestZNeg;
                }
                if (tile == null || !(state.hasCustomBreakingProgress() || tile.canRenderBreaking())
                        || !tile.shouldRenderInPass(pass)) continue;
                AxisAlignedBB bounds = tile.getRenderBoundingBox();
                if (camera != null && bounds != null && bounds != TileEntity.INFINITE_EXTENT_AABB
                        && !camera.isBoundingBoxInFrustum(bounds)) continue;
                if (!prepared) {
                    this.preRenderDamagedBlocks();
                    prepared = true;
                }
                TileEntityRendererDispatcher.instance.render(tile, partialTicks, progress.getPartialBlockDamage());
            }
        } finally {
            if (prepared) this.postRenderDamagedBlocks();
        }
    }

    @Redirect(method = "renderEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;setRenderPosition(DDD)V"))
    private void celeritas$setShadowRenderOrigin(RenderManager renderManager, double x, double y, double z) {
        if (!CommonShadowRenderer.ACTIVE || !CeleritasVintage.options().advanced.useRenderedCameraShadowOrigins) {
            renderManager.setRenderPosition(x, y, z);
            return;
        }

        Vector3d camera = CapturedRenderingState.INSTANCE.getCameraPosition();
        renderManager.setRenderPosition(camera.x, camera.y, camera.z);
        TileEntityRendererDispatcher.staticPlayerX = camera.x;
        TileEntityRendererDispatcher.staticPlayerY = camera.y;
        TileEntityRendererDispatcher.staticPlayerZ = camera.z;
    }

    @Inject(method = "renderEntities", at = @At("RETURN"))
    private void celeritas$restoreShadowRenderOriginAtReturn(Entity renderViewEntity, ICamera camera,
            float partialTicks, CallbackInfo ci) {
        this.celeritas$restoreShadowRenderOrigin(renderViewEntity, partialTicks);
    }

    @Unique
    private void celeritas$restoreShadowRenderOrigin(Entity renderViewEntity, float partialTicks) {
        if (!CommonShadowRenderer.ACTIVE || !CeleritasVintage.options().advanced.useRenderedCameraShadowOrigins) {
            return;
        }

        double x = renderViewEntity.lastTickPosX
                + (renderViewEntity.posX - renderViewEntity.lastTickPosX) * partialTicks;
        double y = renderViewEntity.lastTickPosY
                + (renderViewEntity.posY - renderViewEntity.lastTickPosY) * partialTicks;
        double z = renderViewEntity.lastTickPosZ
                + (renderViewEntity.posZ - renderViewEntity.lastTickPosZ) * partialTicks;
        this.renderManager.setRenderPosition(x, y, z);
        TileEntityRendererDispatcher.staticPlayerX = x;
        TileEntityRendererDispatcher.staticPlayerY = y;
        TileEntityRendererDispatcher.staticPlayerZ = z;
    }

    /**
     * @reason Replace the debug string
     * @author JellySquid
     */
    @Overwrite
    public String getDebugInfoRenders() {
        return this.renderer.getChunksDebugString();
    }

    private final EntityGatherer celeritas$entityGatherer = new EntityGatherer();

    private List<Entity>[] celeritas$collectedEntities;

    @Unique
    private VintageIrisRenderingPipeline celeritas$getVintageIrisPipeline() {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        return pipeline instanceof VintageIrisRenderingPipeline vintagePipeline ? vintagePipeline : null;
    }

    @Unique
    private int celeritas$getEntityShaderId(Entity entity) {
        Object2IntFunction<NamespacedId> entityIds = WorldRenderingSettings.INSTANCE.getEntityIds();
        if (entityIds == null) return -1;
        ResourceLocation location = EntityList.getKey(entity);
        if (location == null) {
            return -1;
        }

        if (this.celeritas$entityIdSource != entityIds) {
            this.celeritas$entityShaderIds.clear();
            this.celeritas$entityIdSource = entityIds;
        }
        int cached = this.celeritas$entityShaderIds.getInt(location);
        if (cached != Integer.MIN_VALUE) return cached;

        NamespacedId id = new NamespacedId(location.getNamespace(), location.getPath());
        int resolved;
        if (entityIds.containsKey(id)) {
            resolved = entityIds.getInt(id);
        } else {
            NamespacedId alias = this.celeritas$getModernEntityAlias(id);
            resolved = alias != null && entityIds.containsKey(alias) ? entityIds.getInt(alias) : -1;
        }
        this.celeritas$entityShaderIds.put(location, resolved);
        return resolved;
    }

    @Unique
    private NamespacedId celeritas$getModernEntityAlias(NamespacedId id) {
        if (!"minecraft".equals(id.getNamespace())) {
            return null;
        }

        return switch (id.getName()) {
            case "ender_crystal" -> new NamespacedId("minecraft", "end_crystal");
            case "villager_golem" -> new NamespacedId("minecraft", "iron_golem");
            case "xp_orb" -> new NamespacedId("minecraft", "experience_orb");
            case "commandblock_minecart" -> new NamespacedId("minecraft", "command_block_minecart");
            case "zombie_pigman" -> new NamespacedId("minecraft", "zombified_piglin");
            case "snowman" -> new NamespacedId("minecraft", "snow_golem");
            case "evocation_illager" -> new NamespacedId("minecraft", "evoker");
            case "vindication_illager" -> new NamespacedId("minecraft", "vindicator");
            case "illusion_illager" -> new NamespacedId("minecraft", "illusioner");
            case "eye_of_ender_signal" -> new NamespacedId("minecraft", "eye_of_ender");
            case "fireworks_rocket" -> new NamespacedId("minecraft", "firework_rocket");
            default -> null;
        };
    }

    @Unique
    private void celeritas$prepareVanillaEntityRenderState(boolean fixedFunction, boolean attenuateSkyLight, float partialTicks) {
        if (fixedFunction) {
            GL20.glUseProgram(0);
            GlStateManager.enableLighting();
            GlStateManager.enableColorMaterial();
        } else {
            GlStateManager.disableLighting();
            GlStateManager.disableColorMaterial();
        }

        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.depthMask(true);
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GlStateManager.enableAlpha();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
        GlStateManager.disableBlend();
        if (this.celeritas$vanillaEntityFogEnabled) {
            GlStateManager.enableFog();
        } else {
            GlStateManager.disableFog();
        }
        GlStateManager.shadeModel(GL11.GL_SMOOTH);

        this.mc.entityRenderer.enableLightmap();
        this.celeritas$prepareVanillaEntityTextureMatrices(attenuateSkyLight, partialTicks);
        this.celeritas$resetVanillaEntityVertexInputs();

        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);

        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.enableTexture2D();
        GlStateManager.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Unique
    private void celeritas$resetVanillaEntityVertexInputs() {
        GL30.glBindVertexArray(0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);

        OpenGlHelper.setClientActiveTexture(OpenGlHelper.lightmapTexUnit);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);

        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);

        for (int attribute = 0; attribute < 16; attribute++) {
            GL20.glDisableVertexAttribArray(attribute);
        }

        GL30.glVertexAttribI3i(celeritas$IRIS_ENTITY_ATTRIBUTE_INDEX, 0, 0, 0);
    }

    @Unique
    private void celeritas$setIrisEntityAttribute(int shaderEntityId) {
        GL30.glVertexAttribI3i(celeritas$IRIS_ENTITY_ATTRIBUTE_INDEX, shaderEntityId, 0, 0);
    }

    @Unique
    private float celeritas$getDaylightFactor(float partialTicks) {
        if (this.world == null || this.world.provider == null || !this.world.provider.hasSkyLight()) {
            return 1.0F;
        }

        float skyAngle = this.world.getCelestialAngle(partialTicks);
        float daylight = 1.0F - (MathHelper.cos(skyAngle * ((float) Math.PI * 2.0F)) * 2.0F + 0.2F);
        daylight = 1.0F - MathHelper.clamp(daylight, 0.0F, 1.0F);
        return MathHelper.clamp(daylight, 0.0F, 1.0F);
    }

    @Unique
    private void celeritas$prepareVanillaEntityTextureMatrices(boolean attenuateSkyLight, float partialTicks) {
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        GL11.glLoadIdentity();

        if (attenuateSkyLight) {
            GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
            GL11.glLoadIdentity();
            GL11.glTranslatef(0.03125F, 0.03125F, 0.03125F);
            GL11.glScalef(0.00390625F, 0.00390625F * this.celeritas$getDaylightFactor(partialTicks), 0.00390625F);
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        }
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
    }

    /**
     * @author embeddedt
     * @reason reimplement entity render loop because vanilla's relies on the renderInfos list
     */
    @Inject(method = "renderEntities", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/RenderGlobal;renderInfos:Ljava/util/List;", ordinal = 0))
    private void renderEntities(Entity renderViewEntity, ICamera camera, float partialTicks, CallbackInfo ci,
                                @Local(ordinal = 1) List<Entity> outlineEntityList,
                                @Local(ordinal = 2) List<Entity> multipassEntityList,
                                @Local(ordinal = 0) double renderViewX,
                                @Local(ordinal = 1) double renderViewY,
                                @Local(ordinal = 2) double renderViewZ) {
        int pass = net.minecraftforge.client.MinecraftForgeClient.getRenderPass();
        if (pass == 0 || celeritas$collectedEntities == null) {
            celeritas$entityGatherer.clear();
            celeritas$collectedEntities = celeritas$entityGatherer.getLoadedEntityList(world);
        }
        EntityPlayerSP player = this.mc.player;
        BlockPos.MutableBlockPos entityBlockPos = new BlockPos.MutableBlockPos();
        Entity.setRenderDistanceWeight(MathHelper.clamp((double)this.mc.gameSettings.renderDistanceChunks / 8.0D, 1.0D, 2.5D) * 1);

        VintageIrisRenderingPipeline irisEntityPipeline = this.celeritas$getVintageIrisPipeline();
        boolean shadowPass = CommonShadowRenderer.ACTIVE;
        GpuProfiler.Section gpuSection = shadowPass
                ? GpuProfiler.Section.SHADOW_ENTITIES
                : GpuProfiler.Section.ENTITIES;
        GpuProfiler.start(gpuSection);
        boolean renderShadowEntities = !shadowPass
                || irisEntityPipeline != null && (irisEntityPipeline.shouldRenderVintageShadowEntities()
                || irisEntityPipeline.shouldRenderVintageShadowPlayer());
        boolean startEntityBatch = renderShadowEntities && irisEntityPipeline != null;
        boolean irisEntityRendering = false;
        boolean irisEntityFallbackRendering = false;
        boolean attenuateEntitySkyLight = false;
        EntityShadowBatch shadows = pass == 0 && !shadowPass && irisEntityPipeline == null
                && this.mc.gameSettings.entityShadows && this.renderManager.isRenderShadow()
                && CeleritasVintage.options().advanced.useEntityOptimizations && !CeleritasShadersApi.getInstance().isShaderPackInUse()
                ? this.renderer.getEntityShadowBatch() : null;
        if (shadows != null) shadows.begin();
        SmoothEntityLight.beginWorldPass(this.world);
        try {
            for(Entity entity : celeritas$collectedEntities[pass]) {
                if (shadowPass && irisEntityPipeline != null && !irisEntityPipeline.shouldRenderVintageShadowEntities()) {
                    boolean playerShadow = irisEntityPipeline.shouldRenderVintageShadowPlayer()
                            && (entity == player || entity == player.getRidingEntity());
                    if (!playerShadow) {
                        continue;
                    }
                }

                // Do regular vanilla checks for visibility
                if(!this.renderManager.shouldRender(entity, camera, renderViewX, renderViewY, renderViewZ) && !entity.isRidingOrBeingRiddenBy(player)) {
                    continue;
                }

                // Check if any corners of the bounding box are in a visible subchunk
                if (!this.renderer.isEntityVisible(entity) && !celeritas$ENDER_DRAGON_ENTITY_ID.equals(EntityList.getKey(entity))) {
                    continue;
                }

                boolean isSleeping = renderViewEntity instanceof EntityLivingBase && ((EntityLivingBase) renderViewEntity).isPlayerSleeping();

                boolean renderShadowViewEntity = shadowPass && irisEntityPipeline != null
                        && irisEntityPipeline.shouldRenderVintageShadowPlayer();
                if ((entity != renderViewEntity || this.mc.gameSettings.thirdPersonView != 0 || isSleeping || renderShadowViewEntity)
                        && (entity.posY < 0.0D || entity.posY >= 256.0D || this.world.isBlockLoaded(entityBlockPos.setPos(entity))))
                {
                    ++this.countEntitiesRendered;
                    if (startEntityBatch) {
                        irisEntityRendering = irisEntityPipeline.beginVintageEntityRendering();
                        irisEntityFallbackRendering = !irisEntityRendering && irisEntityPipeline.beginVintageEntityFallbackRendering();
                        attenuateEntitySkyLight = irisEntityRendering && !irisEntityPipeline.isVintageEntityCompatibilityRenderingActive()
                                && !CeleritasVintage.options().advanced.useShaderEntitySkylight;
                        startEntityBatch = false;
                    }

                    this.celeritas$prepareVanillaEntityRenderState(!irisEntityRendering, attenuateEntitySkyLight, partialTicks);
                    GpuProfiler.count(GpuProfiler.Counter.ENTITY_RENDER_STATE_RESETS);
                    if (shadows != null && entity instanceof EntityLivingBase && entity.isInvisible()) {
                        shadows.flush();
                    }

                    int shaderEntityId = 0;
                    if (irisEntityRendering) {
                        shaderEntityId = this.celeritas$getEntityShaderId(entity);
                        CapturedRenderingState.INSTANCE.setCurrentEntity(shaderEntityId);
                        CapturedRenderingState.INSTANCE.setCurrentRenderedItem(0);
                        irisEntityPipeline.updateVintageEntityUniforms();
                    }

                    if (irisEntityRendering) {
                        this.celeritas$setIrisEntityAttribute(shaderEntityId);
                    }
                    celeritas$recordEntityDraw(entity, shadowPass);
                    boolean maskShadowPlayerColor = shadowPass && entity == renderViewEntity;
                    if (maskShadowPlayerColor) {
                        GlStateManager.colorMask(false, false, false, false);
                    }
                    boolean profileSrp = !shadowPass && GpuProfiler.isProfiling()
                            && SrpModelSupport.supportsEntity(entity.getClass());
                    if (profileSrp) {
                        GpuProfiler.count(GpuProfiler.Counter.SRP_RENDER_CALLS);
                        GpuProfiler.start(GpuProfiler.Section.SRP);
                    }
                    boolean previousWorldRender = TrinketsPlayerRenderCompat.beginWorldRender();
                    try {
                        if (shadows != null) shadows.setTopLevelEntity(entity);
                        this.renderManager.renderEntityStatic(entity, partialTicks, false);
                    } finally {
                        if (shadows != null) shadows.setTopLevelEntity(null);
                        if (irisEntityRendering) irisEntityPipeline.clearVintageEntityOverlay();
                        TrinketsPlayerRenderCompat.endWorldRender(previousWorldRender);
                        if (profileSrp) GpuProfiler.finish(GpuProfiler.Section.SRP);
                        if (maskShadowPlayerColor) {
                            GlStateManager.colorMask(true, true, true, true);
                        }
                    }

                    if (this.isOutlineActive(entity, renderViewEntity, camera))
                    {
                        outlineEntityList.add(entity);
                    }

                    if (this.renderManager.isRenderMultipass(entity)) {
                        if (!shadowPass) SmoothEntityLight.rememberForMultipass(entity, partialTicks);
                        multipassEntityList.add(entity);
                    }
                }
            }
            if (shadows != null) shadows.flush();
        } finally {
            SmoothEntityLight.endWorldPass();
            try {
                this.celeritas$prepareVanillaEntityRenderState(!irisEntityRendering, attenuateEntitySkyLight, partialTicks);
                GpuProfiler.count(GpuProfiler.Counter.ENTITY_RENDER_STATE_RESETS);
            } finally {
                celeritas$endEntityBatch(irisEntityPipeline, irisEntityRendering, irisEntityFallbackRendering);
                GpuProfiler.finish(gpuSection);
            }
        }
    }

    @Redirect(method = "renderEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderEntityStatic(Lnet/minecraft/entity/Entity;FZ)V"))
    private void celeritas$renderWorldEntity(RenderManager renderManager, Entity entity, float partialTicks,
                                            boolean hideDebugBox) {
        VintageIrisRenderingPipeline pipeline = !CommonShadowRenderer.ACTIVE
                && ((MixinRenderManagerAccessor) renderManager).celeritas$isRenderingOutlines() && entity.isGlowing()
                ? this.celeritas$getVintageIrisPipeline() : null;
        int shaderEntityId = pipeline == null ? 0 : this.celeritas$getEntityShaderId(entity);
        boolean shaderOutline = pipeline != null && pipeline.beginVintageEntityOutlineRendering(shaderEntityId);
        boolean previous = TrinketsPlayerRenderCompat.beginWorldRender();
        try {
            if (shaderOutline) this.celeritas$setIrisEntityAttribute(shaderEntityId);
            renderManager.renderEntityStatic(entity, partialTicks, hideDebugBox);
        } finally {
            TrinketsPlayerRenderCompat.endWorldRender(previous);
            if (shaderOutline) {
                try {
                    this.celeritas$setIrisEntityAttribute(0);
                } finally {
                    pipeline.endVintageEntityOutlineRendering();
                }
            }
        }
    }

    @Redirect(method = "renderEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderMultipass(Lnet/minecraft/entity/Entity;F)V"))
    private void celeritas$renderMultipassEntityWithShaderBridge(RenderManager renderManager, Entity entity, float partialTicks) {
        VintageIrisRenderingPipeline irisEntityPipeline = this.celeritas$getVintageIrisPipeline();
        boolean irisEntityRendering = irisEntityPipeline != null && irisEntityPipeline.beginVintageEntityRendering();
        boolean irisEntityFallbackRendering = !irisEntityRendering && irisEntityPipeline != null && irisEntityPipeline.beginVintageEntityFallbackRendering();
        boolean attenuateEntitySkyLight = irisEntityRendering && !irisEntityPipeline.isVintageEntityCompatibilityRenderingActive()
                && !CeleritasVintage.options().advanced.useShaderEntitySkylight;
        boolean shadowPass = CommonShadowRenderer.ACTIVE;
        GpuProfiler.Section gpuSection = shadowPass
                ? GpuProfiler.Section.SHADOW_ENTITIES
                : GpuProfiler.Section.ENTITIES;
        GpuProfiler.start(gpuSection);

        boolean previousWorldRender = TrinketsPlayerRenderCompat.beginWorldRender();
        try {
            if (irisEntityRendering) {
                int shaderEntityId = this.celeritas$getEntityShaderId(entity);
                CapturedRenderingState.INSTANCE.setCurrentEntity(shaderEntityId);
                CapturedRenderingState.INSTANCE.setCurrentRenderedItem(0);
                irisEntityPipeline.updateVintageEntityUniformsAfterBind();
                this.celeritas$prepareVanillaEntityRenderState(!irisEntityRendering, attenuateEntitySkyLight, partialTicks);
                this.celeritas$setIrisEntityAttribute(shaderEntityId);
            } else {
                this.celeritas$prepareVanillaEntityRenderState(!irisEntityRendering, attenuateEntitySkyLight, partialTicks);
            }

            celeritas$recordEntityDraw(entity, shadowPass);
            renderManager.renderMultipass(entity, partialTicks);
        } finally {
            TrinketsPlayerRenderCompat.endWorldRender(previousWorldRender);
            if (irisEntityRendering) irisEntityPipeline.clearVintageEntityOverlay();
            celeritas$endEntityBatch(irisEntityPipeline, irisEntityRendering, irisEntityFallbackRendering);
            GpuProfiler.finish(gpuSection);
        }
    }

    @Unique
    private static void celeritas$endEntityBatch(VintageIrisRenderingPipeline pipeline, boolean shader, boolean fallback) {
        if (shader) {
            try {
                CapturedRenderingState.INSTANCE.setCurrentEntity(0);
                CapturedRenderingState.INSTANCE.setCurrentRenderedItem(0);
                pipeline.resetVintageEntityUniformsBeforeEnd();
            } finally {
                pipeline.endVintageEntityRendering();
            }
        } else if (fallback) {
            pipeline.endVintageEntityFallbackRendering();
        }
    }

    @Unique
    private static void celeritas$recordEntityDraw(Entity entity, boolean shadowPass) {
        if (!GpuProfiler.isProfiling()) {
            return;
        }

        GpuProfiler.Counter counter = shadowPass
                ? GpuProfiler.Counter.SHADOW_ENTITIES
                : GpuProfiler.Counter.ENTITIES;
        if (GpuProfiler.areIdCountersEnabled()) {
            ResourceLocation id = EntityList.getKey(entity);
            GpuProfiler.count(counter, id == null ? entity.getClass().getName() : id.toString());
        } else {
            GpuProfiler.count(counter);
        }
    }
}
