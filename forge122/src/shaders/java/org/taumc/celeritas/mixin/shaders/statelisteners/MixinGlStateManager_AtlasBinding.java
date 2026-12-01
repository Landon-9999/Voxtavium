package org.taumc.celeritas.mixin.shaders.statelisteners;

import net.irisshaders.iris.texture.TextureTracker;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public abstract class MixinGlStateManager_AtlasBinding {
    @Inject(method = "bindTexture", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/GL11;glBindTexture(II)V",
            shift = At.Shift.AFTER, remap = false))
    private static void celeritas$updateAtlasSize(int texture, CallbackInfo ci) {
        if (GlStateManager.activeTextureUnit == 0) TextureTracker.notifyAtlasBindingChanged();
    }
}
