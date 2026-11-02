package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.CameraMatrixTracker;

import java.nio.FloatBuffer;

@Mixin(GlStateManager.class)
public abstract class GlStateManagerCameraMatrixMixin {
    @Inject(method = "matrixMode(I)V", at = @At("HEAD"))
    private static void celeritas$trackMatrixMode(int mode, CallbackInfo ci) {
        CameraMatrixTracker.matrixMode(mode);
    }

    @Inject(method = "loadIdentity()V", at = @At("HEAD"))
    private static void celeritas$trackLoadIdentity(CallbackInfo ci) {
        CameraMatrixTracker.loadIdentity();
    }

    @Inject(method = "pushMatrix()V", at = @At("HEAD"))
    private static void celeritas$trackPushMatrix(CallbackInfo ci) {
        CameraMatrixTracker.pushMatrix();
    }

    @Inject(method = "popMatrix()V", at = @At("HEAD"))
    private static void celeritas$trackPopMatrix(CallbackInfo ci) {
        CameraMatrixTracker.popMatrix();
    }

    @Inject(method = "translate(FFF)V", at = @At("HEAD"))
    private static void celeritas$trackTranslation(float x, float y, float z, CallbackInfo ci) {
        CameraMatrixTracker.translate(x, y, z);
    }

    @Inject(method = "translate(DDD)V", at = @At("HEAD"))
    private static void celeritas$trackTranslation(double x, double y, double z, CallbackInfo ci) {
        CameraMatrixTracker.translate((float)x, (float)y, (float)z);
    }

    @Inject(method = "rotate(FFFF)V", at = @At("HEAD"))
    private static void celeritas$trackRotation(float angle, float x, float y, float z, CallbackInfo ci) {
        CameraMatrixTracker.rotate(angle, x, y, z);
    }

    @Inject(method = "scale(FFF)V", at = @At("HEAD"))
    private static void celeritas$trackScale(float x, float y, float z, CallbackInfo ci) {
        CameraMatrixTracker.scale(x, y, z);
    }

    @Inject(method = "scale(DDD)V", at = @At("HEAD"))
    private static void celeritas$trackScale(double x, double y, double z, CallbackInfo ci) {
        CameraMatrixTracker.scale((float)x, (float)y, (float)z);
    }

    @Inject(method = "multMatrix(Ljava/nio/FloatBuffer;)V", at = @At("HEAD"))
    private static void celeritas$trackMultiplication(FloatBuffer matrix, CallbackInfo ci) {
        CameraMatrixTracker.multMatrix(matrix);
    }

    @Inject(method = "ortho(DDDDDD)V", at = @At("HEAD"))
    private static void celeritas$trackOrtho(double left, double right, double bottom, double top,
                                             double zNear, double zFar, CallbackInfo ci) {
        CameraMatrixTracker.ortho(left, right, bottom, top, zNear, zFar);
    }
}
