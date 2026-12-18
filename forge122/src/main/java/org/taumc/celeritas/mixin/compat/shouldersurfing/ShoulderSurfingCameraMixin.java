// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.mixin.compat.shouldersurfing;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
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

    @WrapWithCondition(method = "project2D", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glGetFloat(ILjava/nio/FloatBuffer;)V"),
            remap = false)
    private boolean celeritas$shouldReadCameraMatrix(int name, FloatBuffer destination) {
        return !CameraMatrixTracker.copyMatrix(name, destination);
    }

    @WrapWithCondition(method = "project2D", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glGetInteger(ILjava/nio/IntBuffer;)V"),
            remap = false)
    private boolean celeritas$shouldReadViewport(int name, IntBuffer destination) {
        return name != GL11.GL_VIEWPORT || !CameraMatrixTracker.copyViewport(destination);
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
