package org.taumc.celeritas.mixin.shaders.statelisteners;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.VintageVanillaRenderingPipeline;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.util.glu.Project;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.render.terrain.ShaderCameraProjection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public class MixinEntityRenderer_Fog {
    @Unique
    private boolean celeritas$cloudProjectionActive;

    @Unique
    private boolean celeritas$ordinaryTerrainFog;

    @Shadow
    public float fogColorRed, fogColorGreen, fogColorBlue;

    @Shadow
    private void setupFog(int startCoords, float partialTicks) {
    }

    @ModifyConstant(method = "renderWorldPass", constant = @Constant(doubleValue = 128.0D), require = 2)
    private double celeritas$adjustCloudRenderOrderHeight(double height) {
        return CeleritasVintage.options().quality.getCloudHeight(Minecraft.getMinecraft().world.provider.getCloudHeight());
    }

    @ModifyExpressionValue(method = "updateFogColor", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/math/Vec3d;dotProduct(Lnet/minecraft/util/math/Vec3d;)D"))
    private double celeritas$ambientTwilightWeight(double facingSun) {
        var quality = CeleritasVintage.options().quality;
        if (!quality.useSmoothSky || !quality.terrainFog
                || IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline) {
            return facingSun;
        }
        var provider = Minecraft.getMinecraft().world.provider;
        return provider.isSurfaceWorld() && provider.getSkyRenderer() == null ? 0.25D : facingSun;
    }

    @Inject(method = "updateFogColor", at = @At("RETURN"))
    private void celeritas$captureFogColor(float partialTicks, CallbackInfo ci) {
        CapturedRenderingState.INSTANCE.setFogColor(this.fogColorRed, this.fogColorGreen, this.fogColorBlue);
    }

    @Inject(method = "setupFog", at = @At("HEAD"))
    private void celeritas$resetFogDensity(int startCoords, float partialTicks, CallbackInfo ci) {
        CapturedRenderingState.INSTANCE.setFogDensity(-1.0F);
        this.celeritas$ordinaryTerrainFog = false;
    }

    @Redirect(method = "setupFog", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;setFogDensity(F)V"))
    private void celeritas$captureFogDensity(float density) {
        CapturedRenderingState.INSTANCE.setFogDensity(density);
        GlStateManager.setFogDensity(density);
    }

    @Inject(method = "setupFog", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/ForgeHooksClient;onFogRender(Lnet/minecraft/client/renderer/EntityRenderer;Lnet/minecraft/entity/Entity;Lnet/minecraft/block/state/IBlockState;FIF)V",
            shift = At.Shift.AFTER, remap = false))
    private void celeritas$configureTerrainFog(int startCoords, float partialTicks, CallbackInfo ci) {
        var settings = CeleritasVintage.options().quality;
        if (settings.terrainFog && settings.terrainFogDistance == 0) {
            return;
        }

        Minecraft client = Minecraft.getMinecraft();
        var camera = client.getRenderViewEntity();
        if (client.world.provider.doesXZShowFog((int) camera.posX, (int) camera.posZ)
                || client.ingameGUI.getBossOverlay().shouldCreateFog()) {
            return;
        }

        if (settings.terrainFog && settings.terrainFogDistance != 0) {
            float distance = settings.getTerrainFogDistance(GlStateManager.fogState.end);
            GlStateManager.setFog(GlStateManager.FogMode.LINEAR);
            GlStateManager.setFogStart(startCoords == -1 ? 0.0F : distance * 0.75F);
            GlStateManager.setFogEnd(distance);
        }

        this.celeritas$ordinaryTerrainFog = true;
    }

    @Redirect(method = "setupFog", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;enableFog()V"))
    private void celeritas$enableSelectedTerrainFog() {
        if (this.celeritas$ordinaryTerrainFog && !CeleritasVintage.options().quality.terrainFog) {
            GlStateManager.disableFog();
        } else {
            GlStateManager.enableFog();
        }
    }

    @Redirect(method = "renderCloudsCheck", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/EntityRenderer;setupFog(IF)V"))
    private void celeritas$reusePreparedCloudFog(EntityRenderer renderer, int startCoords, float partialTicks) {
        if (!this.celeritas$useCloudRenderCache()
                || !GlStateManager.fogState.fog.currentState) {
            this.setupFog(startCoords, partialTicks);
        }
    }

    @Redirect(method = "renderCloudsCheck", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;loadIdentity()V", ordinal = 0))
    private void celeritas$beginCloudProjection() {
        this.celeritas$cloudProjectionActive = this.celeritas$useCloudRenderCache();
        if (this.celeritas$cloudProjectionActive) {
            GlStateManager.pushMatrix();
        } else {
            GlStateManager.loadIdentity();
        }
    }

    @Redirect(method = "renderCloudsCheck", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/util/glu/Project;gluPerspective(FFFF)V", ordinal = 0, remap = false))
    private void celeritas$loadCloudProjection(float fov, float aspect, float near, float far) {
        if (this.celeritas$cloudProjectionActive) {
            GlStateManager.loadIdentity();
        }
        Project.gluPerspective(fov, aspect, near, celeritas$cloudFarPlane(far));
    }

    @Redirect(method = "renderCloudsCheck", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;loadIdentity()V", ordinal = 1))
    private void celeritas$restoreCloudProjection() {
        if (this.celeritas$cloudProjectionActive) {
            GlStateManager.popMatrix();
        } else {
            GlStateManager.loadIdentity();
        }
    }

    @Redirect(method = "renderCloudsCheck", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/util/glu/Project;gluPerspective(FFFF)V", ordinal = 1, remap = false))
    private void celeritas$finishCloudProjection(float fov, float aspect, float near, float far) {
        if (!this.celeritas$cloudProjectionActive) {
            Project.gluPerspective(fov, aspect, near, celeritas$cloudFarPlane(far));
        }
        this.celeritas$cloudProjectionActive = false;
    }

    @Unique
    private static float celeritas$cloudFarPlane(float far) {
        CeleritasShadersApi shaders = CeleritasShadersApi.getInstance();
        return ShaderCameraProjection.farPlane(far, Minecraft.getMinecraft().gameSettings.renderDistanceChunks,
                CeleritasVintage.options().advanced.useShaderCameraClipping
                        && shaders.isShaderPackInUse() && !shaders.isRenderingShadowPass());
    }

    @Unique
    private boolean celeritas$useCloudRenderCache() {
        return CeleritasVintage.options().quality.useFastCloudCache
                && IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageVanillaRenderingPipeline;
    }
}
