// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.features.render.tileentity;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.resources.IResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.SignTextCache;

@Mixin(FontRenderer.class)
public class SignFontReloadMixin {
    @Inject(method = "onResourceManagerReload", at = @At("HEAD"))
    private void celeritas$clearSignText(IResourceManager resources, CallbackInfo ci) {
        SignTextCache.clear();
    }
}
