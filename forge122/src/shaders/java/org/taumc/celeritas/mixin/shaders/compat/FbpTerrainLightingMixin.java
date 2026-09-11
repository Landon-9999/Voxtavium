package org.taumc.celeritas.mixin.shaders.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.terrain.compile.light.LightDataCache;
import org.taumc.celeritas.impl.world.WorldSlice;

@Mixin(value = LightDataCache.class, remap = false)
public abstract class FbpTerrainLightingMixin {
    @WrapOperation(method = "compute", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/IBlockAccess;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/state/IBlockState;",
            remap = true))
    private IBlockState celeritas$sampleOriginalPlacementState(IBlockAccess access, BlockPos pos,
            Operation<IBlockState> original) {
        IBlockState state = original.call(access, pos);
        return access instanceof WorldSlice slice ? slice.getPlacementLightingState(pos, state) : state;
    }
}
