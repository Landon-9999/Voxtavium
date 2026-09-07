// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.IBakedModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RenderItem.class)
public class MixinRenderItem_BlockEntityGlint {
    @WrapOperation(method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/renderer/block/model/IBakedModel;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderItem;renderEffect(Lnet/minecraft/client/renderer/block/model/IBakedModel;)V"))
    private void celeritas$renderBlockEntityItemGlint(RenderItem renderer, IBakedModel model, Operation<Void> original) {
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!(current instanceof VintageIrisRenderingPipeline pipeline)) {
            original.call(renderer, model);
            return;
        }

        int previousAlphaState = pipeline.beginVintageBlockEntityItemGlintRendering();
        try {
            original.call(renderer, model);
        } finally {
            pipeline.endVintageBlockEntityItemGlintRendering(previousAlphaState);
        }
    }
}
