package org.taumc.celeritas.mixin.compat.citnbt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.citnbt.CitGlint;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;

@Mixin(value = RenderItem.class, priority = 1100)
public abstract class CitItemGlintMixin {
    @WrapOperation(method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/renderer/block/model/IBakedModel;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;hasEffect()Z"))
    private boolean celeritas$customItemEffect(ItemStack stack, Operation<Boolean> original) {
        return original.call(stack) || CitRegistry.enabled() && CitGlint.hasEffect(stack, CitRegistry.hand());
    }

    @WrapOperation(method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/renderer/block/model/IBakedModel;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderItem;renderEffect(Lnet/minecraft/client/renderer/block/model/IBakedModel;)V"))
    private void celeritas$captureGlintStack(RenderItem renderer, IBakedModel model, Operation<Void> original,
            ItemStack stack, IBakedModel enclosingModel) {
        if (!CitRegistry.enabled()) {
            original.call(renderer, model);
            return;
        }
        ItemStack previous = CitGlint.swapItem(stack);
        try {
            original.call(renderer, model);
        } finally {
            CitGlint.swapItem(previous);
        }
    }

    @Inject(method = "renderEffect", at = @At("HEAD"), cancellable = true)
    private void celeritas$drawCustomItemGlint(IBakedModel model, CallbackInfo ci) {
        if (CitRegistry.enabled() && CitGlint.renderItem((RenderItem) (Object) this, model)) ci.cancel();
    }
}
