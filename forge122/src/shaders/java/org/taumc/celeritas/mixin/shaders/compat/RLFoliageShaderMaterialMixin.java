package org.taumc.celeritas.mixin.shaders.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.util.EnumBlockRenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.compat.betterfoliage.BetterFoliageCompat;

@Pseudo
@Mixin(targets = "betterfoliage.compat.OptifineCompatWrapper", remap = false)
public abstract class RLFoliageShaderMaterialMixin {
    @WrapOperation(method = {"grass", "leaves"},
            at = @At(value = "INVOKE", target = "Lbetterfoliage/compat/OptifineCompatWrapper;renderAs(JLnet/minecraft/util/EnumBlockRenderType;Lnet/minecraft/client/renderer/BufferBuilder;ZLjava/lang/Runnable;)V"),
            remap = false, require = 0)
    private static void celeritas$captureMaterial(long blockId, EnumBlockRenderType renderType,
            BufferBuilder buffer, boolean enabled, Runnable render, Operation<Void> original) {
        original.call(blockId, renderType, buffer, enabled,
                BetterFoliageCompat.withShaderMaterial(buffer, blockId, enabled, render));
    }
}
