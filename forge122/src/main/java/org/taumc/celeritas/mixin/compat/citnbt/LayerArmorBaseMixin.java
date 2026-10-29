package org.taumc.celeritas.mixin.compat.citnbt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.compat.citnbt.CitArmorContext;
import org.taumc.celeritas.impl.compat.citnbt.CitGlint;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;
import org.taumc.celeritas.impl.compat.citnbt.CitRule;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Mixin(LayerArmorBase.class)
public abstract class LayerArmorBaseMixin {
    @Unique
    private static final Map<ItemArmor, String[]> celeritas$armorTextureNames = new ConcurrentHashMap<>();

    @WrapOperation(method = "doRenderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/layers/LayerArmorBase;renderArmorLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFFLnet/minecraft/inventory/EntityEquipmentSlot;)V"))
    private void celeritas$armorStackContext(LayerArmorBase<?> layer, EntityLivingBase entity,
            float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
            float netHeadYaw, float headPitch, float scale, EntityEquipmentSlot slot, Operation<Void> original) {
        if (!CitRegistry.enabled()) {
            original.call(layer, entity, limbSwing, limbSwingAmount, partialTicks, ageInTicks,
                    netHeadYaw, headPitch, scale, slot);
            return;
        }
        ItemStack previous = CitArmorContext.swap(entity.getItemStackFromSlot(slot));
        try {
            original.call(layer, entity, limbSwing, limbSwingAmount, partialTicks, ageInTicks,
                    netHeadYaw, headPitch, scale, slot);
        } finally {
            CitArmorContext.swap(previous);
        }
    }

    @Inject(method = "getArmorResource(Lnet/minecraft/entity/Entity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/inventory/EntityEquipmentSlot;Ljava/lang/String;)Lnet/minecraft/util/ResourceLocation;",
            at = @At("RETURN"), cancellable = true)
    private void celeritas$armorTexture(Entity entity, ItemStack stack, EntityEquipmentSlot slot,
            String type, CallbackInfoReturnable<ResourceLocation> cir) {
        if (!CitRegistry.enabled()) return;
        CitRule rule = CitRegistry.find(CitRule.Type.ARMOR, stack, EnumHand.MAIN_HAND);
        if (rule == null) return;
        ResourceLocation texture = null;
        if (!rule.textures.isEmpty()) {
            String[] names = celeritas$armorTextureNames.computeIfAbsent((ItemArmor) stack.getItem(),
                    LayerArmorBaseMixin::celeritas$createArmorTextureNames);
            int index = slot == EntityEquipmentSlot.LEGS ? 2 : 0;
            String name = names[index];
            if ("overlay".equals(type)) {
                name = names[index + 1];
            } else if (type != null) {
                name += "_" + type;
            }
            texture = rule.textures.get(name);
        }
        if (texture == null) texture = rule.texture;
        if (texture != null) cir.setReturnValue(CitArmorContext.texture(texture));
    }

    @WrapOperation(method = "renderArmorLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFFLnet/minecraft/inventory/EntityEquipmentSlot;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;hasEffect()Z"))
    private boolean celeritas$customArmorGlint(ItemStack stack, Operation<Boolean> original) {
        return original.call(stack) || (CitRegistry.enabled() && CitGlint.hasEffect(stack, EnumHand.MAIN_HAND));
    }

    @Unique
    private static String[] celeritas$createArmorTextureNames(ItemArmor armor) {
        String material = armor.getArmorMaterial().getName();
        material = material.substring(material.indexOf(':') + 1);
        return new String[] {
                material + "_layer_1", material + "_layer_1_overlay",
                material + "_layer_2", material + "_layer_2_overlay"
        };
    }
}
