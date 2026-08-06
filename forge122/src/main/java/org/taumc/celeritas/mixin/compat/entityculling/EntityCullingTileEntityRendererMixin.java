package org.taumc.celeritas.mixin.compat.entityculling;

import net.minecraft.client.renderer.culling.ICamera;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.entityculling.EntityCullingTileEntityFilter;

import java.util.ArrayDeque;
import java.util.Deque;

@Pseudo
@Mixin(targets = "meldexun.renderlib.renderer.tileentity.TileEntityRenderer", remap = false)
public abstract class EntityCullingTileEntityRendererMixin {
    @Unique
    private final Deque<Boolean> celeritas$filterFrames = new ArrayDeque<>();

    @Inject(method = "setup(Lnet/minecraft/client/renderer/culling/ICamera;FDDD)V",
            at = @At("RETURN"), remap = false, require = 0)
    private void celeritas$captureFilteredTileEntities(ICamera camera, float partialTicks,
            double cameraX, double cameraY, double cameraZ, CallbackInfo ci) {
        if (!EntityCullingTileEntityFilter.isCameraListFilteringEnabled()) {
            this.celeritas$filterFrames.addLast(false);
            return;
        }

        EntityCullingTileEntityFilter.pushFromRenderList(this, CommonShadowRenderer.ACTIVE);
        this.celeritas$filterFrames.addLast(true);
    }

    @Inject(method = "reset()V", at = @At("HEAD"), remap = false, require = 0)
    private void celeritas$releaseFilteredTileEntities(CallbackInfo ci) {
        if (!this.celeritas$filterFrames.isEmpty() && this.celeritas$filterFrames.removeLast()) {
            EntityCullingTileEntityFilter.pop();
        }
    }
}
