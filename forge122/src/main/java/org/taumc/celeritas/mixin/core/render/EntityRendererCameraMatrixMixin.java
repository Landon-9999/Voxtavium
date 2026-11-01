package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraftforge.fml.common.Loader;
import org.lwjgl.util.glu.Project;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.render.terrain.CameraMatrixTracker;
import org.taumc.celeritas.impl.render.terrain.ShaderCameraProjection;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererCameraMatrixMixin {
    @Shadow
    @Final
    private Minecraft mc;

    @Inject(method = "setupCameraTransform(FI)V", at = @At("HEAD"))
    private void celeritas$beginCameraMatrixCapture(float partialTicks, int pass, CallbackInfo ci) {
        Entity camera = this.mc.getRenderViewEntity();
        boolean compatibleCamera = !(camera instanceof EntityLivingBase)
                || !((EntityLivingBase)camera).isPlayerSleeping();
        CameraMatrixTracker.beginCapture(compatibleCamera);
    }

    @Inject(method = "setupCameraTransform(FI)V", at = @At("RETURN"))
    private void celeritas$endCameraMatrixCapture(float partialTicks, int pass, CallbackInfo ci) {
        CameraMatrixTracker.endCapture();
    }

    @Inject(method = "orientCamera", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/fml/common/eventhandler/EventBus;post(Lnet/minecraftforge/fml/common/eventhandler/Event;)Z",
            shift = At.Shift.AFTER, remap = false))
    private void celeritas$captureCameraEventTransform(float partialTicks, CallbackInfo ci) {
        CameraMatrixTracker.synchronizeModelView();
    }

    @Inject(method = "renderWorldPass(IFJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ActiveRenderInfo;updateRenderInfo(Lnet/minecraft/entity/Entity;Z)V",
            shift = At.Shift.AFTER))
    private void celeritas$syncDistantHorizonsCamera(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        if (!Loader.isModLoaded("distanthorizons")) {
            return;
        }

        Entity camera = this.mc.getRenderViewEntity();
        double x = camera.lastTickPosX + (camera.posX - camera.lastTickPosX) * partialTicks;
        double y = camera.lastTickPosY + (camera.posY - camera.lastTickPosY) * partialTicks;
        double z = camera.lastTickPosZ + (camera.posZ - camera.lastTickPosZ) * partialTicks;
        this.mc.getRenderManager().viewerPosX = x;
        this.mc.getRenderManager().viewerPosY = y;
        this.mc.getRenderManager().viewerPosZ = z;
    }

    @Redirect(
            method = "setupCameraTransform(FI)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;matrixMode(I)V")
    )
    private void celeritas$trackMatrixMode(int mode) {
        GlStateManager.matrixMode(mode);
        CameraMatrixTracker.matrixMode(mode);
    }

    @Redirect(
            method = "setupCameraTransform(FI)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;loadIdentity()V")
    )
    private void celeritas$trackLoadIdentity() {
        GlStateManager.loadIdentity();
        CameraMatrixTracker.loadIdentity();
    }

    @Redirect(
            method = {
                    "setupCameraTransform(FI)V",
                    "renderHand(FI)V",
                    "renderWorldPass(IFJ)V"
            },
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/util/glu/Project;gluPerspective(FFFF)V", remap = false)
    )
    private void celeritas$trackPerspective(float fovY, float aspect, float zNear, float zFar) {
        CeleritasShadersApi shaders = CeleritasShadersApi.getInstance();
        zFar = ShaderCameraProjection.farPlane(zFar, this.mc.gameSettings.renderDistanceChunks,
                CeleritasVintage.options().advanced.useShaderCameraClipping
                        && shaders.isShaderPackInUse() && !shaders.isRenderingShadowPass());
        Project.gluPerspective(fovY, aspect, zNear, zFar);
        CameraMatrixTracker.perspective(fovY, aspect, zNear, zFar);
    }

    @Redirect(
            method = {
                    "setupCameraTransform(FI)V",
                    "applyBobbing(F)V",
                    "orientCamera(F)V"
            },
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;translate(FFF)V")
    )
    private void celeritas$trackTranslation(float x, float y, float z) {
        GlStateManager.translate(x, y, z);
        CameraMatrixTracker.translate(x, y, z);
    }

    @Redirect(
            method = {
                    "setupCameraTransform(FI)V",
                    "hurtCameraEffect(F)V",
                    "applyBobbing(F)V",
                    "orientCamera(F)V"
            },
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;rotate(FFFF)V")
    )
    private void celeritas$trackRotation(float angle, float x, float y, float z) {
        GlStateManager.rotate(angle, x, y, z);
        CameraMatrixTracker.rotate(angle, x, y, z);
    }

    @Redirect(
            method = "setupCameraTransform(FI)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;scale(FFF)V")
    )
    private void celeritas$trackScale(float x, float y, float z) {
        GlStateManager.scale(x, y, z);
        CameraMatrixTracker.scale(x, y, z);
    }

    @Redirect(
            method = "setupCameraTransform(FI)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;scale(DDD)V")
    )
    private void celeritas$trackScale(double x, double y, double z) {
        GlStateManager.scale(x, y, z);
        CameraMatrixTracker.scale((float)x, (float)y, (float)z);
    }
}
