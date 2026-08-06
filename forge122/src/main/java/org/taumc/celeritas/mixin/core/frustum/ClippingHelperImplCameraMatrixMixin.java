package org.taumc.celeritas.mixin.core.frustum;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.culling.ClippingHelperImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.celeritas.impl.render.terrain.CameraMatrixTracker;

import java.nio.FloatBuffer;

@Mixin(ClippingHelperImpl.class)
public abstract class ClippingHelperImplCameraMatrixMixin {
    @Redirect(
            method = "init()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;getFloat(ILjava/nio/FloatBuffer;)V")
    )
    private void celeritas$useTrackedCameraMatrix(int name, FloatBuffer destination) {
        if (!CameraMatrixTracker.copyMatrix(name, destination)) {
            GlStateManager.getFloat(name, destination);
        }
    }
}
