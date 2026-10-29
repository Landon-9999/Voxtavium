package org.taumc.celeritas.mixin.compat.citnbt;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.EnumHandSide;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.compat.citnbt.CitModels;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;

@Mixin(RenderItem.class)
public abstract class CitRenderItemMixin {
    @ModifyReturnValue(method = "getItemModelWithOverrides", at = @At("RETURN"))
    private IBakedModel celeritas$selectCitModel(IBakedModel model, ItemStack stack, World world, EntityLivingBase entity) {
        return CitModels.select(model, stack, world, entity);
    }

    @WrapOperation(method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/EntityLivingBase;Lnet/minecraft/client/renderer/block/model/ItemCameraTransforms$TransformType;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderItem;getItemModelWithOverrides(Lnet/minecraft/item/ItemStack;Lnet/minecraft/world/World;Lnet/minecraft/entity/EntityLivingBase;)Lnet/minecraft/client/renderer/block/model/IBakedModel;"))
    private IBakedModel celeritas$selectCitHandModel(RenderItem renderer, ItemStack stack, World world,
            EntityLivingBase entity, Operation<IBakedModel> original, ItemStack renderedStack,
            EntityLivingBase renderedEntity, ItemCameraTransforms.TransformType transform, boolean leftHand) {
        EnumHand previous = CitRegistry.swapHand(celeritas$hand(entity, transform));
        try {
            return original.call(renderer, stack, world, entity);
        } finally {
            CitRegistry.swapHand(previous);
        }
    }

    @WrapOperation(method = "renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/EntityLivingBase;Lnet/minecraft/client/renderer/block/model/ItemCameraTransforms$TransformType;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderItem;renderItemModel(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/renderer/block/model/IBakedModel;Lnet/minecraft/client/renderer/block/model/ItemCameraTransforms$TransformType;Z)V"))
    private void celeritas$renderCitHandModel(RenderItem renderer, ItemStack stack, IBakedModel model,
            ItemCameraTransforms.TransformType transform, boolean leftHand, Operation<Void> original,
            ItemStack renderedStack, EntityLivingBase entity, ItemCameraTransforms.TransformType renderedTransform,
            boolean renderedLeftHand) {
        EnumHand previous = CitRegistry.swapHand(celeritas$hand(entity, transform));
        try {
            original.call(renderer, stack, model, transform, leftHand);
        } finally {
            CitRegistry.swapHand(previous);
        }
    }

    private static EnumHand celeritas$hand(EntityLivingBase entity, ItemCameraTransforms.TransformType transform) {
        if (entity == null) return EnumHand.MAIN_HAND;
        boolean left = transform == ItemCameraTransforms.TransformType.FIRST_PERSON_LEFT_HAND
                || transform == ItemCameraTransforms.TransformType.THIRD_PERSON_LEFT_HAND;
        boolean right = transform == ItemCameraTransforms.TransformType.FIRST_PERSON_RIGHT_HAND
                || transform == ItemCameraTransforms.TransformType.THIRD_PERSON_RIGHT_HAND;
        if (!left && !right) return EnumHand.MAIN_HAND;
        return left == (entity.getPrimaryHand() == EnumHandSide.LEFT) ? EnumHand.MAIN_HAND : EnumHand.OFF_HAND;
    }
}
