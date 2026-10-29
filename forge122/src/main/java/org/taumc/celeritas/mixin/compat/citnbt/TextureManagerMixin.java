package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.renderer.texture.TextureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.citnbt.CitAnimations;

@Mixin(TextureManager.class)
public class TextureManagerMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void celeritas$tickCitAnimations(CallbackInfo ci) {
        CitAnimations.tick((TextureManager) (Object) this);
    }
}
