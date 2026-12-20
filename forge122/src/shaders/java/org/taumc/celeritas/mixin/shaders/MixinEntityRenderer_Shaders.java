package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.IrisConstants;
import net.irisshaders.iris.IrisVintage;
import net.irisshaders.iris.compat.dh.DHCompat;
import net.irisshaders.iris.compat.dh.DistantHorizonsEventBridge;
import net.irisshaders.iris.fantastic.ParticleRenderingPhase;
import net.irisshaders.iris.fantastic.PhasedParticleEngine;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import net.irisshaders.iris.pipeline.CommonIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.pipeline.VanillaRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.properties.ParticleRenderingSettings;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.uniforms.IrisTimeUniforms;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.taumc.celeritas.impl.benchmark.BenchmarkRecorder;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.terrain.CameraMatrixTracker;
import org.taumc.celeritas.mixin.core.terrain.ActiveRenderInfoAccessor;
import org.lwjgl.BufferUtils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.taumc.celeritas.impl.render.entity.SmoothEntityLight;

import java.nio.FloatBuffer;
import java.lang.reflect.Method;

@Mixin(EntityRenderer.class)
public abstract class MixinEntityRenderer_Shaders {
    @Unique
    private static Method iris$glGetFloat;

    @Shadow
    public Minecraft mc;

    @Shadow
    private boolean renderHand;

    @Shadow
    private int frameCount;

    @Shadow
    protected abstract void setupFog(int mode, float partialTicks);

    @Invoker("renderCloudsCheck")
    protected abstract void iris$invokeRenderCloudsCheck(RenderGlobal renderer, float partialTicks, int pass,
            double x, double y, double z);

    @Invoker("renderHand")
    protected abstract void iris$invokeRenderHand(float partialTicks, int pass);

    @Unique
    private WorldRenderingPipeline iris$pipeline;

    @Unique
    private boolean iris$weatherBridgeActive;

    @Unique
    private final FloatBuffer iris$modelViewBuffer = BufferUtils.createFloatBuffer(16);

    @Unique
    private final FloatBuffer iris$handProjectionBuffer = BufferUtils.createFloatBuffer(16);

    @Unique
    private final Matrix4f iris$projectionMatrix = new Matrix4f();

    @Unique
    private final Matrix4f iris$handProjectionMatrix = new Matrix4f();

    @Unique
    private final Matrix4f iris$handDepthScaleMatrix = new Matrix4f().scaling(1.0F, 1.0F, IrisConstants.DEPTH);

    @Unique
    private final Matrix4f iris$modelViewMatrix = new Matrix4f();

    @Unique
    private final Matrix4f iris$inverseModelViewMatrix = new Matrix4f();

    @Unique
    private final Vector3f iris$cameraOffset = new Vector3f();

    @Unique
    private void iris$captureGbufferMatrices(float partialTicks) {
        this.iris$modelViewBuffer.clear();
        iris$getFloatMatrix(2982, this.iris$modelViewBuffer);
        CapturedRenderingState.INSTANCE.setGbufferProjection(
                this.iris$projectionMatrix.set(ActiveRenderInfoAccessor.getProjectionMatrix()));
        Matrix4f modelView = this.iris$modelViewMatrix.set(this.iris$modelViewBuffer);
        Entity camera = this.mc.getRenderViewEntity();
        double baseX = camera.lastTickPosX + (camera.posX - camera.lastTickPosX) * partialTicks;
        double baseY = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * partialTicks;
        double baseZ = camera.lastTickPosZ + (camera.posZ - camera.lastTickPosZ) * partialTicks;
        this.iris$inverseModelViewMatrix.set(modelView).invert()
                .transformPosition(this.iris$cameraOffset.set(0.0F, 0.0F, 0.0F));
        boolean useRenderedCameraNormalization = CeleritasVintage.options().advanced.useRenderedCameraMatrixNormalization;
        double cameraX = baseX + this.iris$cameraOffset.x;
        double cameraY = baseY + this.iris$cameraOffset.y;
        double cameraZ = baseZ + this.iris$cameraOffset.z;
        if (!useRenderedCameraNormalization) {
            Vec3d cameraPosition = ActiveRenderInfo.projectViewFromEntity(camera, partialTicks);
            cameraX = cameraPosition.x;
            cameraY = cameraPosition.y;
            cameraZ = cameraPosition.z;
        }
        CapturedRenderingState.INSTANCE.setCameraPosition(cameraX, cameraY, cameraZ);
        float renderedCameraOffsetX = (float) (cameraX - baseX);
        float renderedCameraOffsetY = (float) (cameraY - baseY);
        float renderedCameraOffsetZ = (float) (cameraZ - baseZ);
        if (useRenderedCameraNormalization || this.mc.gameSettings.thirdPersonView > 0) {
            DistantHorizonsEventBridge.setCameraOffset(
                    renderedCameraOffsetX,
                    renderedCameraOffsetY,
                    renderedCameraOffsetZ);
        } else {
            DistantHorizonsEventBridge.setCameraOffset(0.0F, camera.getEyeHeight(), 0.0F);
        }

        if (Float.isFinite(renderedCameraOffsetX)
                && Float.isFinite(renderedCameraOffsetY)
                && Float.isFinite(renderedCameraOffsetZ)) {
            modelView.translate(renderedCameraOffsetX, renderedCameraOffsetY, renderedCameraOffsetZ);
        }

        CapturedRenderingState.INSTANCE.setGbufferModelView(modelView);
    }

    @Unique
    private static void iris$getFloatMatrix(int name, FloatBuffer destination) {
        if (CameraMatrixTracker.copyMatrix(name, destination)) {
            return;
        }

        iris$getCurrentGlMatrix(name, destination);
    }

    @Unique
    private static void iris$getCurrentGlMatrix(int name, FloatBuffer destination) {
        try {
            if (iris$glGetFloat == null) {
                iris$glGetFloat = Class.forName("org.lwjglx.opengl.GL11")
                        .getMethod("glGetFloat", int.class, FloatBuffer.class);
            }
            iris$glGetFloat.invoke(null, name, destination);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unable to capture the OpenGL camera matrices", e);
        }
    }

    @Unique
    private void iris$pushHandProjection() {
        this.iris$handProjectionBuffer.clear();
        iris$getCurrentGlMatrix(2983, this.iris$handProjectionBuffer);
        this.iris$handProjectionMatrix.set(this.iris$handProjectionBuffer)
                .mulLocal(this.iris$handDepthScaleMatrix);
        this.iris$handProjectionBuffer.clear();
        this.iris$handProjectionMatrix.get(this.iris$handProjectionBuffer);

        GlStateManager.matrixMode(5889);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.multMatrix(this.iris$handProjectionBuffer);
        GlStateManager.matrixMode(5888);
    }

    @Unique
    private void iris$popHandProjection() {
        GlStateManager.matrixMode(5889);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(5888);
    }

    @Unique
    private void iris$bindDefaultFramebuffer() {
        if (this.iris$pipeline instanceof CommonIrisRenderingPipeline pipeline) {
            pipeline.bindDefault();
        }
    }

    @Unique
    private boolean iris$isVanillaPipeline() {
        return this.iris$pipeline == null || this.iris$pipeline instanceof VanillaRenderingPipeline;
    }

    @Unique
    private boolean iris$areShadersActive() {
        return IrisCommon.getIrisConfig() != null
                && IrisCommon.getIrisConfig().areShadersEnabled()
                && IrisCommon.getCurrentPack().isPresent();
    }

    @Unique
    private VintageIrisRenderingPipeline iris$getVintagePipeline() {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (pipeline instanceof VintageIrisRenderingPipeline) {
            return (VintageIrisRenderingPipeline) pipeline;
        }

        return null;
    }

    @Inject(method = "renderRainSnow(F)V", at = @At("HEAD"), cancellable = true)
    private void iris$beginWeatherShaderBridge(float partialTicks, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.iris$getVintagePipeline();
        if (pipeline != null && !pipeline.shouldRenderWeather()) {
            ci.cancel();
            return;
        }
        this.iris$weatherBridgeActive = pipeline != null && pipeline.beginVintageWeatherRendering();
    }

    @Redirect(
            method = "addRainParticles",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/settings/GameSettings;particleSetting:I"
            )
    )
    private int iris$applyWeatherParticleDirective(GameSettings settings) {
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        return pipeline != null && !pipeline.shouldRenderWeatherParticles() ? 2 : settings.particleSetting;
    }

    @Inject(method = "renderRainSnow(F)V", at = @At("RETURN"))
    private void iris$endWeatherShaderBridge(float partialTicks, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.iris$getVintagePipeline();
        if (this.iris$weatherBridgeActive && pipeline != null) {
            pipeline.endVintageWeatherRendering();
        }
        this.iris$weatherBridgeActive = false;
    }

    @Inject(method = "updateCameraAndRender(FJ)V", at = @At("HEAD"))
    private void iris$startFrame(float partialTicks, long nanoTime, CallbackInfo ci) {
        GpuProfiler.beginFrame(BenchmarkRecorder.getGpuFrameIndex());
        GpuProfiler.start(GpuProfiler.Section.GPU_FRAME);
        SystemTimeUniforms.COUNTER.beginFrame();
        SmoothEntityLight.beginFrame();
        SystemTimeUniforms.TIMER.beginFrame(System.nanoTime());
    }

    @Inject(method = "updateCameraAndRender(FJ)V", at = @At("RETURN"))
    private void celeritas$finishGpuFrame(float partialTicks, long nanoTime, CallbackInfo ci) {
        GpuProfiler.finish(GpuProfiler.Section.GPU_FRAME);
        GpuProfiler.endFrame();
    }

    @Unique
    private double celeritas$cloudOrderHeight() {
        if (this.iris$getVintagePipeline() != null) {
            return Double.NEGATIVE_INFINITY;
        }
        return CeleritasVintage.options().quality.getCloudHeight(this.mc.world.provider.getCloudHeight());
    }

    @ModifyConstant(method = "renderWorldPass", constant = @Constant(doubleValue = 128.0D), require = 2)
    private double celeritas$adjustCloudRenderOrderHeight(double height,
            @Share("cloudsMoved") LocalBooleanRef cloudsMoved) {
        return cloudsMoved.get() ? Double.POSITIVE_INFINITY : this.celeritas$cloudOrderHeight();
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/EntityRenderer;renderRainSnow(F)V"))
    private void celeritas$prepareWeather(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci,
            @Local RenderGlobal renderer, @Local Entity camera, @Local(ordinal = 0) double x,
            @Local(ordinal = 1) double y, @Local(ordinal = 2) double z,
            @Share("cloudsMoved") LocalBooleanRef cloudsMoved) {
        VintageIrisRenderingPipeline pipeline = this.iris$getVintagePipeline();
        if (pass == 2 && pipeline != null && pipeline.getPendingParticleOrder() != ParticleRenderingSettings.AFTER) {
            pipeline.beginTranslucents();
        }
        if (this.mc.world.getRainStrength(partialTicks) > 0.0F && this.mc.gameSettings.shouldRenderClouds() == 2
                && camera.posY + camera.getEyeHeight() >= this.celeritas$cloudOrderHeight()) {
            GlStateManager.depthMask(true);
            this.iris$invokeRenderCloudsCheck(renderer, partialTicks, pass, x, y, z);
            cloudsMoved.set(true);
            this.setupFog(0, partialTicks);
            this.mc.profiler.endStartSection("weather");
        }
        GlStateManager.depthMask(pipeline != null && pipeline.shouldWriteRainAndSnowToDepthBuffer());
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/particle/ParticleManager;renderLitParticles(Lnet/minecraft/entity/Entity;F)V"))
    private void iris$beginTranslucentStageBeforeParticles(int pass, float partialTicks, long finishTimeNano,
            CallbackInfo ci, @Local ParticleManager particles, @Local Entity camera,
            @Share("mixedParticles") LocalBooleanRef mixedParticles) {
        if (pass == 2 && this.iris$pipeline != null) {
            if (this.iris$pipeline instanceof VintageIrisRenderingPipeline vintagePipeline) {
                vintagePipeline.renderOpaqueFbpPlacements();
                if (vintagePipeline.getPendingParticleOrder() == ParticleRenderingSettings.MIXED) {
                    PhasedParticleEngine phased = (PhasedParticleEngine) particles;
                    phased.setParticleRenderingPhase(ParticleRenderingPhase.OPAQUE);
                    try {
                        particles.renderParticles(camera, partialTicks);
                    } finally {
                        phased.setParticleRenderingPhase(ParticleRenderingPhase.EVERYTHING);
                    }
                    mixedParticles.set(true);
                }
            }
            if (this.iris$pipeline instanceof VintageIrisRenderingPipeline vintagePipeline
                    && vintagePipeline.usesSplitHandRendering()) {
                vintagePipeline.beginHand();
                if (this.renderHand) {
                    GlStateManager.matrixMode(5889);
                    GlStateManager.pushMatrix();
                    GlStateManager.matrixMode(5888);
                    GlStateManager.pushMatrix();
                    VintageHandRenderer.setPhase(VintageHandRenderer.Phase.SOLID);
                    try {
                        this.iris$invokeRenderHand(partialTicks, pass);
                    } finally {
                        VintageHandRenderer.clearPhase();
                        GlStateManager.matrixMode(5888);
                        GlStateManager.popMatrix();
                        GlStateManager.matrixMode(5889);
                        GlStateManager.popMatrix();
                        GlStateManager.matrixMode(5888);
                    }
                }
            }
            if (!(this.iris$pipeline instanceof VintageIrisRenderingPipeline vintagePipeline)
                    || vintagePipeline.getPendingParticleOrder() != ParticleRenderingSettings.BEFORE) {
                this.iris$pipeline.beginTranslucents();
            }
        }
    }

    @WrapOperation(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/particle/ParticleManager;renderParticles(Lnet/minecraft/entity/Entity;F)V"))
    private void iris$renderRemainingParticles(ParticleManager particles, Entity camera, float partialTicks,
            Operation<Void> original, @Share("mixedParticles") LocalBooleanRef mixedParticles) {
        if (!mixedParticles.get()) {
            original.call(particles, camera, partialTicks);
            return;
        }
        PhasedParticleEngine phased = (PhasedParticleEngine) particles;
        phased.setParticleRenderingPhase(ParticleRenderingPhase.TRANSLUCENT);
        try {
            original.call(particles, camera, partialTicks);
        } finally {
            phased.setParticleRenderingPhase(ParticleRenderingPhase.EVERYTHING);
        }
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At("HEAD"))
    private void iris$setupPipeline(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        if (pass == 2) {
            BenchmarkRecorder.onWorldRenderStart();
            GpuProfiler.start(GpuProfiler.Section.WORLD);
        }

        this.iris$pipeline = null;

        if (pass != 2 || this.mc.world == null || this.mc.getRenderViewEntity() == null) {
            return;
        }

        DHCompat.checkFrame();
        DistantHorizonsEventBridge.reloadIfPending();

        if (!this.iris$areShadersActive()) {
            DistantHorizonsEventBridge.configureForWorldRender(false);
            return;
        }

        IrisTimeUniforms.updateTime();
        CapturedRenderingState.INSTANCE.setTickDelta(partialTicks);

        Entity camera = this.mc.getRenderViewEntity();
        CapturedRenderingState.INSTANCE.setCloudTime((camera.world.getWorldTime() + partialTicks) * 0.03F);

        NamespacedId dimensionId = IrisVintage.getCurrentDimension();
        IrisCommon.lastDimension = dimensionId;
        this.iris$pipeline = IrisCommon.getPipelineManager().preparePipeline(dimensionId);
        this.iris$pipeline.setPhase(net.irisshaders.iris.pipeline.WorldRenderingPhase.NONE);
        DistantHorizonsEventBridge.configureForWorldRender(true);
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;clear(I)V", ordinal = 0))
    private void iris$bindMainFramebufferBeforeVanillaClear(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        if (pass == 2 && this.iris$isVanillaPipeline()) {
            IrisVintage.resetVanillaGlState();
        }
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ActiveRenderInfo;updateRenderInfo(Lnet/minecraft/entity/Entity;Z)V", shift = At.Shift.AFTER))
    private void iris$beginLevelRendering(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        if (pass == 2 && this.iris$pipeline != null) {
            this.iris$captureGbufferMatrices(partialTicks);
            this.iris$pipeline.beginLevelRendering();
            if (this.iris$isVanillaPipeline()) {
                IrisVintage.resetVanillaGlState();
            }
            this.iris$bindDefaultFramebuffer();
        }
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/culling/ICamera;setPosition(DDD)V", shift = At.Shift.AFTER))
    private void iris$prepareBeforeSky(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci,
            @Local RenderGlobal renderer, @Local ICamera frustum, @Local Entity camera) {
        if (this.iris$isVanillaPipeline()) return;

        this.mc.profiler.startSection("terrain_setup");
        try {
            this.setupFog(0, partialTicks);
            this.mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
            RenderHelper.disableStandardItemLighting();
            renderer.setupTerrain(camera, partialTicks, frustum, this.frameCount, this.mc.player.isSpectator());
            this.mc.profiler.endStartSection("shadows");
            this.iris$pipeline.renderShadows(null, null);
            this.iris$bindDefaultFramebuffer();
        } finally {
            this.mc.profiler.endSection();
        }
    }

    @WrapOperation(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;renderSky(FI)V"))
    private void celeritas$centerSky(RenderGlobal renderer, float partialTicks, int pass, Operation<Void> original) {
        FloatBuffer sky = this.iris$modelViewBuffer;
        sky.put(0, ActiveRenderInfoAccessor.getModelViewMatrix(), 0, 16);
        sky.put(12, 0.0F).put(13, 0.0F).put(14, 0.0F);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.loadIdentity();
            GlStateManager.multMatrix(sky);
            original.call(renderer, partialTicks, pass);
        } finally {
            GlStateManager.matrixMode(5888);
            GlStateManager.popMatrix();
        }
    }

    @WrapWithCondition(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;setupTerrain(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/renderer/culling/ICamera;IZ)V"))
    private boolean iris$setupTerrainAtVanillaTime(RenderGlobal renderer, Entity camera, double ticks, ICamera frustum,
            int frame, boolean spectator) {
        return this.iris$isVanillaPipeline();
    }

    @WrapOperation(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/ForgeHooksClient;dispatchRenderLast(Lnet/minecraft/client/renderer/RenderGlobal;F)V",
            remap = false))
    private void celeritas$scopeLateWorldRendering(RenderGlobal renderer, float partialTicks, Operation<Void> original) {
        VintageIrisRenderingPipeline pipeline = this.iris$getVintagePipeline();
        if (pipeline == null) {
            original.call(renderer, partialTicks);
            return;
        }
        pipeline.renderVintageWorldLast(() -> original.call(renderer, partialTicks));
    }

    @WrapOperation(method = "renderHand(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemRenderer;renderItemInFirstPerson(F)V"))
    private void iris$renderShaderHand(ItemRenderer renderer, float partialTicks, Operation<Void> original) {
        VintageIrisRenderingPipeline pipeline = this.iris$getVintagePipeline();
        if (pipeline == null) {
            original.call(renderer, partialTicks);
            return;
        }

        VintageHandRenderer.Phase phase = VintageHandRenderer.getPhase();
        boolean automaticPhase = phase == VintageHandRenderer.Phase.NONE;
        if (automaticPhase) {
            phase = pipeline.usesSplitHandRendering()
                    ? VintageHandRenderer.Phase.TRANSLUCENT
                    : VintageHandRenderer.Phase.LEGACY;
            VintageHandRenderer.setPhase(phase);
        }

        boolean active = pipeline.beginVintageHandRendering(phase);
        boolean projection = active && CeleritasVintage.options().advanced.useShaderHandDepth;
        try {
            if (projection) {
                this.iris$pushHandProjection();
            }
            original.call(renderer, partialTicks);
        } finally {
            if (active) {
                pipeline.endVintageHandRendering();
            }
            if (projection) {
                this.iris$popHandProjection();
            }
            if (automaticPhase) {
                VintageHandRenderer.clearPhase();
            }
        }
    }

    @Redirect(method = "renderHand(FI)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemRenderer;renderOverlays(F)V"))
    private void iris$renderOverlaysOnce(ItemRenderer itemRenderer, float partialTicks) {
        if (VintageHandRenderer.getPhase() != VintageHandRenderer.Phase.SOLID) {
            itemRenderer.renderOverlays(partialTicks);
        }
    }

    @Redirect(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;clear(I)V", ordinal = 1))
    private void iris$preserveWorldDepthForShaderHand(int mask) {
        if (this.iris$isVanillaPipeline()) {
            GlStateManager.clear(mask);
        }
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At("TAIL"))
    private void iris$finalizeLevelRendering(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        if (pass != 2) {
            return;
        }

        try {
            if (this.iris$pipeline != null) {
                this.iris$pipeline.finalizeLevelRendering();
                this.iris$pipeline = null;
            }
        } finally {
            GpuProfiler.finish(GpuProfiler.Section.WORLD);
            BenchmarkRecorder.onWorldRenderEnd();
        }
    }
}
