package org.taumc.celeritas.mixin.shaders.compat;

// SPDX-License-Identifier: LGPL-3.0-or-later

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.compat.dh.LodRendererEvents;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.color.BlockColors;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.IFluidBlock;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.shaders.ShaderWaterSprite;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.block.ClientBlockStateColorCache", remap = false)
public abstract class DistantHorizonsFluidColorMixin {
    @Shadow @Final private IBlockState blockState;
    @Unique private boolean celeritas$vanillaWater;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void celeritas$identifyWater(CallbackInfo ci) {
        var block = this.blockState.getBlock();
        this.celeritas$vanillaWater = block == Blocks.WATER || block == Blocks.FLOWING_WATER;
    }

    @ModifyExpressionValue(method = "getColor", at = @At(value = "FIELD",
            target = "Lcom/seibel/distanthorizons/common/wrappers/block/ClientBlockStateColorCache;baseColor:I"))
    private int celeritas$waterBaseColor(int color) {
        return this.celeritas$vanillaWater && LodRendererEvents.useShaderWaterColor()
                ? ShaderWaterSprite.distantBase(color) : color;
    }

    @WrapOperation(method = "getColor", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/color/BlockColors;getColor(Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;)I",
            remap = true), remap = false, require = 0)
    private int celeritas$preserveFluidTint(BlockColors colors, IBlockState state, World world,
            BlockPos pos, Operation<Integer> original) {
        if (state.getBlock() instanceof IFluidBlock fluidBlock) {
            Fluid fluid = fluidBlock.getFluid();
            if (fluid != null && fluid != FluidRegistry.WATER && fluid != FluidRegistry.LAVA) {
                return fluid.getColor(world, pos);
            }
        }
        return original.call(colors, state, world, pos);
    }
}
