package org.taumc.celeritas.mixin.shaders.compat;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.tileentity.TileEntity;
import org.taumc.celeritas.impl.compat.entityculling.EntityCullingTileEntityFilter;
import org.taumc.celeritas.impl.render.terrain.TileEntityRenderToggle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "meldexun.renderlib.renderer.tileentity.TileEntityRenderer", remap = false)
public abstract class EntityCullingRenderLibTileEntityMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void celeritas$skipDisabledTileEntity(TileEntity tileEntity, ICamera camera, float partialTicks,
            double cameraX, double cameraY, double cameraZ, CallbackInfoReturnable<Boolean> cir) {
        if (TileEntityRenderToggle.isDisabled(tileEntity)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isOcclusionCulled", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void celeritas$keepBlockEntityShadowCasters(TileEntity tileEntity,
            CallbackInfoReturnable<Boolean> cir) {
        if (CommonShadowRenderer.ACTIVE && EntityCullingTileEntityFilter.isShaderCompatibilityEnabled()) {
            cir.setReturnValue(!EntityCullingTileEntityFilter.shouldRenderShadow(tileEntity));
        }
    }

    @Inject(method = "setCanBeOcclusionCulled", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void celeritas$preserveCameraCullingStateDuringShadow(TileEntity tileEntity, boolean canBeCulled,
            CallbackInfo ci) {
        if (CommonShadowRenderer.ACTIVE && EntityCullingTileEntityFilter.isShaderCompatibilityEnabled()) {
            EntityCullingTileEntityFilter.recordShadowEligibility(tileEntity, canBeCulled);
            ci.cancel();
        } else if (!canBeCulled
                && IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline
                && EntityCullingTileEntityFilter.commitCombinedEligibility(tileEntity, false)) {
            ci.cancel();
        }
    }
}
