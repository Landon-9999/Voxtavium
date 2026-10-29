package org.taumc.celeritas.mixin.compat.citnbt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.layers.LayerElytra;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.compat.citnbt.CitArmorContext;
import org.taumc.celeritas.impl.compat.citnbt.CitGlint;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;
import org.taumc.celeritas.impl.compat.citnbt.CitRule;

@Mixin(LayerElytra.class)
public abstract class LayerElytraMixin {
    @WrapOperation(method = "doRenderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/RenderLivingBase;bindTexture(Lnet/minecraft/util/ResourceLocation;)V"))
    private void celeritas$elytraTexture(RenderLivingBase<?> renderer, ResourceLocation texture,
            Operation<Void> original, @Local(argsOnly = true) EntityLivingBase entity) {
        if (CitRegistry.enabled()) {
            CitRule rule = CitRegistry.find(CitRule.Type.ELYTRA,
                    entity.getItemStackFromSlot(EntityEquipmentSlot.CHEST), EnumHand.MAIN_HAND);
            if (rule != null && rule.texture != null) {
                texture = CitArmorContext.texture(rule.texture);
            }
        }
        original.call(renderer, texture);
    }

    @WrapOperation(method = "doRenderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/LayerArmorBase;renderEnchantedGlint(Lnet/minecraft/client/renderer/entity/RenderLivingBase;Lnet/minecraft/entity/EntityLivingBase;Lnet/minecraft/client/model/ModelBase;FFFFFFF)V"))
    private void celeritas$elytraGlintContext(RenderLivingBase<?> renderer, EntityLivingBase entity,
            ModelBase model, float limbSwing, float limbSwingAmount, float partialTicks,
            float ageInTicks, float netHeadYaw, float headPitch, float scale, Operation<Void> original) {
        if (!CitRegistry.enabled()) {
            original.call(renderer, entity, model, limbSwing, limbSwingAmount, partialTicks,
                    ageInTicks, netHeadYaw, headPitch, scale);
            return;
        }
        ItemStack previous = CitArmorContext.swap(entity.getItemStackFromSlot(EntityEquipmentSlot.CHEST));
        try {
            original.call(renderer, entity, model, limbSwing, limbSwingAmount, partialTicks,
                    ageInTicks, netHeadYaw, headPitch, scale);
        } finally {
            CitArmorContext.swap(previous);
        }
    }

    @WrapOperation(method = "doRenderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;isItemEnchanted()Z"))
    private boolean celeritas$customElytraGlint(ItemStack stack, Operation<Boolean> original) {
        return original.call(stack) || (CitRegistry.enabled() && CitGlint.hasEffect(stack, EnumHand.MAIN_HAND));
    }
}
