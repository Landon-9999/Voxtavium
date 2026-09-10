// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.features.render.tileentity;

import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.SpawnerPreviewGlint;

@Mixin(LayerArmorBase.class)
public class SpawnerArmorGlintMixin {
    @Inject(method = "renderEnchantedGlint", at = @At("HEAD"), cancellable = true)
    private static void celeritas$skipPreviewArmorGlint(CallbackInfo ci) {
        if (SpawnerPreviewGlint.isSuppressed()) ci.cancel();
    }
}
