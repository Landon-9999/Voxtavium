/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.pipeline.PipelineManager;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.shaders.EntityMaterialModelCache;

@Mixin(value = PipelineManager.class, remap = false)
public abstract class MixinPipelineManager_EntityMaterials {
    @Inject(method = "preparePipeline", at = @At("RETURN"))
    private void celeritas$refreshModelMaterials(CallbackInfoReturnable<WorldRenderingPipeline> ci) {
        EntityMaterialModelCache.refresh();
    }

    @Inject(method = "destroyPipeline", at = @At("RETURN"))
    private void celeritas$releaseModelMaterials(CallbackInfo ci) {
        EntityMaterialModelCache.refresh();
    }
}
