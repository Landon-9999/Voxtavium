package org.taumc.celeritas.mixin.core.terrain;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLeaves;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;

@Mixin(BlockLeaves.class)
public class BlockLeavesMixin {
    @ModifyExpressionValue(method = {"isOpaqueCube", "shouldSideBeRendered"},
            at = @At(value = "FIELD", target = "Lnet/minecraft/block/BlockLeaves;leavesFancy:Z"))
    private boolean celeritas$useShaderLeafVisibility(boolean fancy) {
        return fancy || CeleritasVintage.options().advanced.useShaderFancyLeaves
                && CeleritasShadersApi.getInstance().isShaderPackInUse();
    }

    @Inject(method = "shouldSideBeRendered", at = @At("HEAD"), cancellable = true)
    private void celeritas$cullAdjacentLeaves(IBlockState state, IBlockAccess world, BlockPos pos,
            EnumFacing side, CallbackInfoReturnable<Boolean> cir) {
        if (!CeleritasVintage.options().performance.useLeafFaceCulling) {
            return;
        }

        BlockPos adjacentPos = pos.offset(side);
        IBlockState adjacentState = world.getBlockState(adjacentPos);
        if (!adjacentState.isFullCube()) {
            return;
        }
        Block adjacentBlock = adjacentState.getBlock();

        if (adjacentBlock instanceof BlockLeaves
                || adjacentState.getMaterial() == Material.LEAVES
                || adjacentBlock.isLeaves(adjacentState, world, adjacentPos)) {
            cir.setReturnValue(false);
        }
    }
}
