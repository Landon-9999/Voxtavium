package org.taumc.celeritas.mixin.shaders.compat;

import org.embeddedt.embeddium.impl.render.ShaderModBridge;
import org.taumc.celeritas.CeleritasVintage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "meldexun.entityculling.EntityCulling", remap = false)
public abstract class EntityCullingModeMixin {
    @Inject(method = "useOpenGlBasedCulling", at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private static void celeritas$useSoftwareCullingWithShaders(CallbackInfoReturnable<Boolean> cir) {
        if (CeleritasVintage.options().advanced.useShaderEntityCullingCompatibility
                && ShaderModBridge.areShadersEnabled()) {
            cir.setReturnValue(false);
        }
    }
}
