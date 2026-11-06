package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.light.DynamicLighting;

@Mixin(World.class)
public abstract class DynamicLightWorldMixin {
    @ModifyReturnValue(method = "getCombinedLight", at = @At("RETURN"))
    private int celeritas$applyReceiverLight(int packedLight, BlockPos pos, int lightValue) {
        return DynamicLighting.getQueriedLight((World) (Object) this, pos, packedLight);
    }
}
