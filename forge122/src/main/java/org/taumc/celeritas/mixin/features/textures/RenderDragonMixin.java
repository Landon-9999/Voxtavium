package org.taumc.celeritas.mixin.features.textures;

import net.minecraft.client.renderer.entity.RenderDragon;
import net.minecraft.entity.boss.EntityDragon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

@Mixin(RenderDragon.class)
public abstract class RenderDragonMixin {
    @Inject(method = "renderModel(Lnet/minecraft/entity/boss/EntityDragon;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ModelBase;render(Lnet/minecraft/entity/Entity;FFFFFF)V",
                    ordinal = 1, shift = At.Shift.AFTER))
    private void celeritas$renderEmissiveDragon(EntityDragon dragon, float limbSwing, float swingAmount,
            float age, float yaw, float pitch, float scale, CallbackInfo ci) {
        if (EmissiveTextures.suffix() == null || dragon.isInvisible()) return;
        EmissiveTextures.renderModel(((RenderDragon) (Object) this).getMainModel(), dragon,
                limbSwing, swingAmount, age, yaw, pitch, scale);
    }
}
