package org.taumc.celeritas.mixin.shaders.compat;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.fastentityrender.FastEntityRenderShaderBatchOwner;
import org.taumc.celeritas.impl.shaders.HandPatchDraw;

@Pseudo
@Mixin(targets = {"meldexun.fastentityrender.renderer.LegacyModelRenderer",
        "meldexun.fastentityrender.renderer.PersistentModelRenderer"}, remap = false)
public abstract class FastEntityRenderDisposalMixin {
    @WrapWithCondition(method = "renderBatch", at = @At(value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glDrawArrays(III)V"))
    private boolean celeritas$drawHandPatches(int mode, int first, int count) {
        if (!VintageHandRenderer.isTessellating()) return true;
        HandPatchDraw.draw(mode, first, count);
        return false;
    }

    @Inject(method = "dispose", at = @At("HEAD"))
    private void celeritas$disposeShaderBatch(CallbackInfo ci) {
        ((FastEntityRenderShaderBatchOwner) this).celeritas$deleteShaderBatch();
    }
}
