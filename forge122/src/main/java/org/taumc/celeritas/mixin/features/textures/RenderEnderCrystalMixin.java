package org.taumc.celeritas.mixin.features.textures;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.RenderEnderCrystal;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

@Mixin(RenderEnderCrystal.class)
public abstract class RenderEnderCrystalMixin {
    @WrapOperation(method = "doRender(Lnet/minecraft/entity/item/EntityEnderCrystal;DDDFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ModelBase;render(Lnet/minecraft/entity/Entity;FFFFFF)V"),
            require = 2)
    private void celeritas$renderEmissiveCrystal(ModelBase model, Entity crystal, float limbSwing, float swingAmount,
            float age, float yaw, float pitch, float scale, Operation<Void> draw) {
        draw.call(model, crystal, limbSwing, swingAmount, age, yaw, pitch, scale);
        if (EmissiveTextures.suffix() == null || crystal.isInvisible()) return;
        EmissiveTextures.renderModel(model, crystal, limbSwing, swingAmount, age, yaw, pitch, scale);
    }
}
