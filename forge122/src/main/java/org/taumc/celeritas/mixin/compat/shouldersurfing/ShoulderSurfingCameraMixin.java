// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.mixin.compat.shouldersurfing;

import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.shouldersurfing.ShoulderSurfingCompat;
import org.taumc.celeritas.impl.render.terrain.CameraMatrixTracker;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

@Pseudo
@Mixin(targets = "com.teamderpy.shouldersurfing.client.ShoulderRenderer", remap = false)
public abstract class ShoulderSurfingCameraMixin {
    @Unique
    private boolean celeritas$transparentPlayerDepthMask;

    @Redirect(method = "offsetCamera", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;translate(DDD)V", remap = true),
            remap = false, require = 0)
    private void celeritas$trackShoulderTranslation(double x, double y, double z) {
        GlStateManager.translate(x, y, z);
        CameraMatrixTracker.translate((float)x, (float)y, (float)z);
    }

    @Redirect(method = "offsetCamera", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;translate(FFF)V", remap = true),
            remap = false, require = 0)
    private void celeritas$trackVanillaTranslation(float x, float y, float z) {
        GlStateManager.translate(x, y, z);
        CameraMatrixTracker.translate(x, y, z);
    }

    @Redirect(method = "project2D", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glGetFloat(ILjava/nio/FloatBuffer;)V"),
            remap = false)
    private void celeritas$useTrackedCameraMatrix(int name, FloatBuffer destination) {
        if (!CameraMatrixTracker.copyMatrix(name, destination)) {
            GL11.glGetFloatv(name, destination);
        }
    }

    @Redirect(method = "project2D", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glGetInteger(ILjava/nio/IntBuffer;)V"),
            remap = false)
    private void celeritas$useTrackedViewport(int name, IntBuffer destination) {
        if (!CameraMatrixTracker.copyViewport(destination)) {
            GL11.glGetIntegerv(name, destination);
        }
    }

    @Redirect(method = "offsetCrosshair", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;pushMatrix()V", remap = true),
            remap = false)
    private void celeritas$trackCrosshairMatrix() {
        ShoulderSurfingCompat.pushCrosshairMatrix();
    }

    @Inject(method = "clearCrosshairOffset", at = @At("HEAD"), cancellable = true, remap = false)
    private void celeritas$clearTrackedCrosshairMatrix(CallbackInfo ci) {
        if (ShoulderSurfingCompat.popCrosshairMatrix()) {
            ci.cancel();
        }
    }

    @Redirect(method = "preRenderCameraEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;depthMask(Z)V", remap = true),
            remap = false)
    private void celeritas$disableTransparentPlayerDepthWrites(boolean enabled) {
        if (CeleritasVintage.options().advanced.useCpuCameraMatrices) {
            GL11.glDepthMask(false);
            this.celeritas$transparentPlayerDepthMask = true;
        } else {
            GlStateManager.depthMask(enabled);
        }
    }

    @Inject(method = "postRenderCameraEntity", at = @At("RETURN"), remap = false)
    private void celeritas$restoreTransparentPlayerDepthMask(CallbackInfo ci) {
        if (this.celeritas$transparentPlayerDepthMask) {
            GL11.glDepthMask(true);
            this.celeritas$transparentPlayerDepthMask = false;
        }
    }
}
