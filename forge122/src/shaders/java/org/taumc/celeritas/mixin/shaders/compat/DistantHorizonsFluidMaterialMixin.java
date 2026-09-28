package org.taumc.celeritas.mixin.shaders.compat;

// SPDX-License-Identifier: LGPL-3.0-or-later

import net.minecraft.block.state.IBlockState;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.IFluidBlock;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.common.wrappers.block.BlockStateWrapper", remap = false)
public abstract class DistantHorizonsFluidMaterialMixin {
    @Shadow @Final public IBlockState blockState;

    @Inject(method = "getMaterialId()B", at = @At("RETURN"), cancellable = true, require = 0)
    private void celeritas$preserveFluidMaterial(CallbackInfoReturnable<Byte> cir) {
        if (cir.getReturnValueB() != 12
                || this.blockState == null
                || !(this.blockState.getBlock() instanceof IFluidBlock fluidBlock)) {
            return;
        }
        Fluid fluid = fluidBlock.getFluid();
        if (fluid != null && fluid != FluidRegistry.WATER && fluid != FluidRegistry.LAVA) {
            cir.setReturnValue((byte) 0);
        }
    }
}
