// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.minecraft.client.renderer.tileentity.TileEntityBeaconRenderer;
import org.taumc.celeritas.CeleritasVintage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TileEntityBeaconRenderer.class)
public class MixinTileEntityBeaconRenderer_Shaders {
    @Inject(method = "renderBeacon(DDDDDLjava/util/List;D)V", at = @At("HEAD"), cancellable = true)
    private void celeritas$skipShadowBeacon(CallbackInfo ci) {
        if (CommonShadowRenderer.ACTIVE && CeleritasVintage.options().advanced.useShadowBeamSuppression) {
            ci.cancel();
        }
    }

    @Inject(method = "renderBeamSegment(DDDDDDII[FDD)V", at = @At("HEAD"), cancellable = true)
    private static void celeritas$skipShadowBeamSegment(CallbackInfo ci) {
        if (CommonShadowRenderer.ACTIVE && CeleritasVintage.options().advanced.useShadowBeamSuppression) {
            ci.cancel();
        }
    }
}
