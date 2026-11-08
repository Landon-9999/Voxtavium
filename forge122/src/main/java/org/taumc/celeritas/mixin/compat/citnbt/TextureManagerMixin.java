package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.compat.citnbt.CitAnimations;

@Mixin(TextureManager.class)
public class TextureManagerMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void celeritas$tickCitAnimations(CallbackInfo ci) {
        CitAnimations.tick((TextureManager) (Object) this);
    }

    @Inject(method = "loadTexture", at = @At("RETURN"))
    private void celeritas$invalidateCitAnimations(ResourceLocation location, ITextureObject texture,
            CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue()) CitAnimations.invalidate(location);
    }
}
