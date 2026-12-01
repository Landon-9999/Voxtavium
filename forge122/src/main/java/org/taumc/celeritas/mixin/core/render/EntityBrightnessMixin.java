package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.entity.SmoothEntityLight;

@Mixin(Entity.class)
public abstract class EntityBrightnessMixin {
    @ModifyExpressionValue(method = "getBrightnessForRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getCombinedLight(Lnet/minecraft/util/math/BlockPos;I)I"))
    private int celeritas$recordVanillaEyeLight(int packedLight) {
        SmoothEntityLight.recordEyeLight((Entity) (Object) this, packedLight);
        return packedLight;
    }

    @ModifyExpressionValue(method = "getBrightnessForRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;isBlockLoaded(Lnet/minecraft/util/math/BlockPos;)Z"))
    private boolean celeritas$recordUnloadedEyeLight(boolean loaded) {
        if (!loaded) SmoothEntityLight.recordEyeLight((Entity) (Object) this, 0);
        return loaded;
    }
}
