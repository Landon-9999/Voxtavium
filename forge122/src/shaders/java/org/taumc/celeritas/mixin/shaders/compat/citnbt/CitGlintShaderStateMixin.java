package org.taumc.celeritas.mixin.shaders.compat.citnbt;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.gl.blending.BlendMode;
import net.irisshaders.iris.gl.blending.BlendModeStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.citnbt.CitGlint;

@Mixin(value = CitGlint.State.class, remap = false)
public abstract class CitGlintShaderStateMixin {
    @Shadow private int texture;
    @Unique private boolean celeritas$blendLocked;
    @Unique private boolean celeritas$captured;
    @Unique private boolean celeritas$deferredEnabled;
    @Unique private BlendMode celeritas$deferredBlend;

    @Inject(method = "capture", at = @At("RETURN"))
    private void celeritas$captureDeferredBlend(CallbackInfo ci) {
        celeritas$captured = true;
        celeritas$blendLocked = BlendModeStorage.isBlendLocked();
        if (celeritas$blendLocked) {
            celeritas$deferredEnabled = CitBlendModeStorageAccessor.getOriginalBlendEnable();
            celeritas$deferredBlend = CitBlendModeStorageAccessor.getOriginalBlend();
        }
    }

    @Inject(method = "restore", at = @At("RETURN"))
    private void celeritas$restoreDeferredBlend(CallbackInfo ci) {
        if (!celeritas$captured) return;
        celeritas$captured = false;
        if (celeritas$blendLocked) {
            CitBlendModeStorageAccessor.setOriginalBlendEnable(celeritas$deferredEnabled);
            CitBlendModeStorageAccessor.setOriginalBlend(celeritas$deferredBlend);
            celeritas$deferredBlend = null;
            celeritas$blendLocked = false;
        }
        var pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (pipeline != null) pipeline.onSetShaderTexture(texture);
    }
}
