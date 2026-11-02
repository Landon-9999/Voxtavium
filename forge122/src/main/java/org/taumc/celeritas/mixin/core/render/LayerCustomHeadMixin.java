package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.renderer.entity.layers.LayerCustomHead;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Items;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.entity.AsyncSkullProfiles;

@Mixin(LayerCustomHead.class)
public class LayerCustomHeadMixin {
    @Inject(method = "doRenderLayer", at = @At("HEAD"))
    private void celeritas$resolveSkullProfile(EntityLivingBase entity, float limbSwing, float limbSwingAmount,
                                              float partialTicks, float ageInTicks, float netHeadYaw,
                                              float headPitch, float scale, CallbackInfo ci) {
        ItemStack stack = entity.getItemStackFromSlot(EntityEquipmentSlot.HEAD);
        if (stack.getItem() == Items.SKULL && stack.getMetadata() == 3) {
            AsyncSkullProfiles.update(stack);
        }
    }
}
