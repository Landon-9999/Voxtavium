package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.IrisConstants;
import net.irisshaders.iris.IrisVintage;
import net.irisshaders.iris.compat.dh.DHCompat;
import net.irisshaders.iris.compat.dh.DistantHorizonsEventBridge;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import net.irisshaders.iris.pipeline.CommonIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.pipeline.VanillaRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.uniforms.IrisTimeUniforms;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldProvider;
import net.minecraftforge.client.IRenderHandler;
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
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.gen.Invoker;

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

    @Invoker("renderHand")
    protected abstract void iris$invokeRenderHand(float partialTicks, int pass);

    @Unique
    private WorldRenderingPipeline iris$pipeline;

    @Unique
    private boolean iris$handBridgeActive;

    @Unique
    private boolean iris$handProjectionActive;

    @Unique
    private boolean iris$automaticHandPhase;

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
        Vec3d cameraPosition = ActiveRenderInfo.projectViewFromEntity(camera, partialTicks);
        CapturedRenderingState.INSTANCE.setCameraPosition(cameraPosition.x, cameraPosition.y, cameraPosition.z);
        float renderedCameraOffsetX = (float) (cameraPosition.x - baseX);
        float renderedCameraOffsetY = (float) (cameraPosition.y - baseY);
        float renderedCameraOffsetZ = (float) (cameraPosition.z - baseZ);
        boolean useRenderedCameraNormalization = CeleritasVintage.options().advanced.useRenderedCameraMatrixNormalization;
        if (useRenderedCameraNormalization || this.mc.gameSettings.thirdPersonView > 0) {
            DistantHorizonsEventBridge.setCameraOffset(
                    renderedCameraOffsetX,
                    renderedCameraOffsetY,
                    renderedCameraOffsetZ);
        } else {
            DistantHorizonsEventBridge.setCameraOffset(0.0F, camera.getEyeHeight(), 0.0F);
        }

        if (useRenderedCameraNormalization) {
            this.iris$cameraOffset.set(
                    renderedCameraOffsetX,
                    renderedCameraOffsetY,
                    renderedCameraOffsetZ);
        } else {
            this.iris$inverseModelViewMatrix.set(modelView).invert()
                    .transformPosition(this.iris$cameraOffset.set(0.0F, 0.0F, 0.0F));
        }

        if (Float.isFinite(this.iris$cameraOffset.x)
                && Float.isFinite(this.iris$cameraOffset.y)
                && Float.isFinite(this.iris$cameraOffset.z)) {
            modelView.translate(this.iris$cameraOffset);
        }

        CapturedRenderingState.INSTANCE.setGbufferModelView(modelView);
    }

    @Unique
    private static void iris$getFloatMatrix(int name, FloatBuffer destination) {
        if (CameraMatrixTracker.copyMatrix(name, destination)) {
            return;
        }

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
        iris$getFloatMatrix(2983, this.iris$handProjectionBuffer);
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

    @Redirect(
            method = "renderRainSnow",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/WorldProvider;getWeatherRenderer()Lnet/minecraftforge/client/IRenderHandler;"
            )
    )
    private IRenderHandler celeritas$useShaderCompatibleWeatherRenderer(WorldProvider provider) {
        IRenderHandler renderer = provider.getWeatherRenderer();
        if (this.iris$getVintagePipeline() != null
                && renderer != null
                && renderer.getClass().getName().equals("org.orecruncher.dsurround.client.renderer.weather.RenderWeather")) {
            return null;
        }
        return renderer;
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
        SystemTimeUniforms.TIMER.beginFrame(System.nanoTime());
    }

    @Inject(method = "updateCameraAndRender(FJ)V", at = @At("RETURN"))
    private void celeritas$finishGpuFrame(float partialTicks, long nanoTime, CallbackInfo ci) {
        GpuProfiler.finish(GpuProfiler.Section.GPU_FRAME);
        GpuProfiler.endFrame();
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/EntityRenderer;renderRainSnow(F)V"))
    private void celeritas$applyWeatherDepthDirective(int pass, float partialTicks, long finishTimeNano,
            CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.iris$getVintagePipeline();
        if (pass == 2 && pipeline != null && pipeline.shouldRenderParticlesBeforeDeferred()) {
            pipeline.beginTranslucents();
        }
        if (pipeline != null && pipeline.shouldWriteRainAndSnowToDepthBuffer()) {
            GlStateManager.depthMask(true);
        }
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/particle/ParticleManager;renderLitParticles(Lnet/minecraft/entity/Entity;F)V"))
    private void iris$beginTranslucentStageBeforeParticles(int pass, float partialTicks, long finishTimeNano,
            CallbackInfo ci) {
        if (pass == 2 && this.iris$pipeline != null) {
            if (this.iris$pipeline instanceof VintageIrisRenderingPipeline vintagePipeline) {
                vintagePipeline.renderOpaqueFbpPlacements();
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
                    || !vintagePipeline.shouldRenderParticlesBeforeDeferred()) {
                this.iris$pipeline.beginTranslucents();
            }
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

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderGlobal;setupTerrain(Lnet/minecraft/entity/Entity;DLnet/minecraft/client/renderer/culling/ICamera;IZ)V", shift = At.Shift.AFTER))
    private void iris$runPreparePass(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        if (pass == 2 && this.iris$pipeline != null) {
            this.mc.profiler.endStartSection("shadows");
            try {
                this.iris$pipeline.renderShadows(null, null);
                this.iris$bindDefaultFramebuffer();
            } finally {
                this.mc.profiler.endStartSection("terrain_setup");
            }
        }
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

    @Inject(method = "renderHand(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemRenderer;renderItemInFirstPerson(F)V"))
    private void iris$beginHandShaderBridge(float partialTicks, int pass, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = this.iris$getVintagePipeline();
        if (pipeline == null) {
            return;
        }

        VintageHandRenderer.Phase phase = VintageHandRenderer.getPhase();
        if (phase == VintageHandRenderer.Phase.NONE) {
            phase = pipeline.usesSplitHandRendering()
                    ? VintageHandRenderer.Phase.TRANSLUCENT
                    : VintageHandRenderer.Phase.LEGACY;
            VintageHandRenderer.setPhase(phase);
            this.iris$automaticHandPhase = true;
        }

        this.iris$handBridgeActive = pipeline.beginVintageHandRendering(phase);
        if (this.iris$handBridgeActive && CeleritasVintage.options().advanced.useShaderHandDepth) {
            this.iris$pushHandProjection();
            this.iris$handProjectionActive = true;
        }
    }

    @Inject(method = "renderHand(FI)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemRenderer;renderItemInFirstPerson(F)V", shift = At.Shift.AFTER))
    private void iris$endHandShaderBridge(float partialTicks, int pass, CallbackInfo ci) {
        if (this.iris$handBridgeActive) {
            VintageIrisRenderingPipeline pipeline = this.iris$getVintagePipeline();
            if (pipeline != null) {
                pipeline.endVintageHandRendering();
            }

            if (this.iris$handProjectionActive) {
                this.iris$popHandProjection();
                this.iris$handProjectionActive = false;
            }
        }

        if (this.iris$automaticHandPhase) {
            VintageHandRenderer.clearPhase();
            this.iris$automaticHandPhase = false;
        }
        this.iris$handBridgeActive = false;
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
