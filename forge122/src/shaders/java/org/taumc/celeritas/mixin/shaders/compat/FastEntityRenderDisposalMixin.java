package org.taumc.celeritas.mixin.shaders.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.fastentityrender.FastEntityRenderShaderBatchOwner;

@Pseudo
@Mixin(targets = {"meldexun.fastentityrender.renderer.LegacyModelRenderer",
        "meldexun.fastentityrender.renderer.PersistentModelRenderer"}, remap = false)
public abstract class FastEntityRenderDisposalMixin {
    @Inject(method = "dispose", at = @At("HEAD"))
    private void celeritas$disposeShaderBatch(CallbackInfo ci) {
        ((FastEntityRenderShaderBatchOwner) this).celeritas$deleteShaderBatch();
    }
}
