package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.celeritas.impl.render.terrain.CameraMatrixTracker;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;

@Mixin(ActiveRenderInfo.class)
public abstract class ActiveRenderInfoCameraMatrixMixin {
    @Redirect(
            method = "updateRenderInfo(Lnet/minecraft/entity/Entity;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;getFloat(ILjava/nio/FloatBuffer;)V")
    )
    private static void celeritas$useTrackedCameraMatrix(int name, FloatBuffer destination) {
        if (!CameraMatrixTracker.copyMatrix(name, destination)) {
            GlStateManager.getFloat(name, destination);
        }
    }

    @Redirect(
            method = "updateRenderInfo(Lnet/minecraft/entity/Entity;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;glGetInteger(ILjava/nio/IntBuffer;)V")
    )
    private static void celeritas$useTrackedViewport(int name, IntBuffer destination) {
        if (!CameraMatrixTracker.copyViewport(destination)) {
            GlStateManager.glGetInteger(name, destination);
        }
    }
}
