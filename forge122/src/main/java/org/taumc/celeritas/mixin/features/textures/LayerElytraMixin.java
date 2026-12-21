package org.taumc.celeritas.mixin.features.textures;

import net.minecraft.client.model.ModelElytra;
import net.minecraft.client.renderer.entity.layers.LayerElytra;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

@Mixin(LayerElytra.class)
public abstract class LayerElytraMixin {
    @Shadow @Final private ModelElytra modelElytra;

    @Inject(method = "doRenderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ModelElytra;render(Lnet/minecraft/entity/Entity;FFFFFF)V",
                    shift = At.Shift.AFTER))
    private void celeritas$renderEmissiveWings(EntityLivingBase entity, float limbSwing, float swingAmount,
            float partialTicks, float age, float yaw, float pitch, float scale, CallbackInfo ci) {
        EmissiveTextures.renderModel(this.modelElytra, entity, limbSwing, swingAmount, age, yaw, pitch, scale);
    }
}
