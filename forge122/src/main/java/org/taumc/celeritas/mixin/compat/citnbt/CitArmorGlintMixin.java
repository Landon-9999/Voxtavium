package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.citnbt.CitGlint;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;

@Mixin(value = LayerArmorBase.class, priority = 1100)
public abstract class CitArmorGlintMixin {
    @Inject(method = "renderEnchantedGlint", at = @At("HEAD"), cancellable = true)
    private static void celeritas$drawCustomArmorGlint(RenderLivingBase<?> renderer, EntityLivingBase entity,
            ModelBase model, float limbSwing, float limbSwingAmount, float partialTicks, float age,
            float yaw, float pitch, float scale, CallbackInfo ci) {
        if (CitRegistry.enabled()
                && CitGlint.renderArmor(entity, model, limbSwing, limbSwingAmount, partialTicks, age, yaw, pitch, scale)) {
            ci.cancel();
        }
    }
}
