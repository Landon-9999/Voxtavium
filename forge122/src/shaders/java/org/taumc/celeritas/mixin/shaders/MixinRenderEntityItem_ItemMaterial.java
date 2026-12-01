package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.entity.RenderEntityItem;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.shaders.RenderedItemMaterial;

@Mixin(RenderEntityItem.class)
public abstract class MixinRenderEntityItem_ItemMaterial {
    @WrapOperation(method = "doRender(Lnet/minecraft/entity/item/EntityItem;DDDFF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderItem;renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/renderer/block/model/IBakedModel;)V"), require = 2)
    private void celeritas$drawDroppedMaterial(RenderItem renderer, ItemStack stack, IBakedModel model, Operation<Void> draw) {
        int previous = CapturedRenderingState.INSTANCE.getCurrentRenderedItem();
        try {
            RenderedItemMaterial.applyEntityStack(stack);
            draw.call(renderer, stack, model);
        } finally {
            RenderedItemMaterial.set(previous);
        }
    }
}
