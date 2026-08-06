package org.taumc.celeritas.mixin.core.render;

import net.minecraft.block.state.IBlockState;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.common.property.IExtendedBlockState;
import net.minecraftforge.common.property.IUnlistedProperty;
import net.minecraftforge.fluids.BlockFluidBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.render.fluid.CeleritasFluidExtendedBlockState;
import org.taumc.celeritas.impl.world.cloned.CeleritasBlockAccess;

@Mixin(value = BlockFluidBase.class, remap = false)
public abstract class BlockFluidBaseMixin {
    @Unique
    private static final ThreadLocal<BlockPos.MutableBlockPos> CELERITAS$FLUID_POS =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    @Redirect(
            method = "getExtendedState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/common/property/IExtendedBlockState;withProperty(Lnet/minecraftforge/common/property/IUnlistedProperty;Ljava/lang/Object;)Lnet/minecraftforge/common/property/IExtendedBlockState;"
            )
    )
    private IExtendedBlockState celeritas$batchFluidProperties(IExtendedBlockState state,
            IUnlistedProperty<Object> property, Object value) {
        CeleritasFluidExtendedBlockState batchedState = state instanceof CeleritasFluidExtendedBlockState
                ? (CeleritasFluidExtendedBlockState)state
                : new CeleritasFluidExtendedBlockState(state);
        return batchedState.withProperty(property, value);
    }

    @Redirect(
            method = "getExtendedState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/math/BlockPos;add(III)Lnet/minecraft/util/math/BlockPos;",
                    remap = true
            ),
            remap = false
    )
    private BlockPos celeritas$reuseAddedFluidPos(BlockPos instance, int x, int y, int z,
            IBlockState oldState, IBlockAccess world, BlockPos pos) {
        if (!(world instanceof CeleritasBlockAccess)) {
            return instance.add(x, y, z);
        }
        return CELERITAS$FLUID_POS.get().setPos(
                instance.getX() + x,
                instance.getY() + y,
                instance.getZ() + z
        );
    }

    @Redirect(
            method = "getExtendedState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/math/BlockPos;down(I)Lnet/minecraft/util/math/BlockPos;",
                    remap = true
            ),
            remap = false
    )
    private BlockPos celeritas$reuseLowerFluidPos(BlockPos instance, int amount,
            IBlockState oldState, IBlockAccess world, BlockPos pos) {
        if (!(world instanceof CeleritasBlockAccess)) {
            return instance.down(amount);
        }
        return CELERITAS$FLUID_POS.get().setPos(
                instance.getX(),
                instance.getY() - amount,
                instance.getZ()
        );
    }

    @Redirect(
            method = "getExtendedState",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/util/math/BlockPos;offset(Lnet/minecraft/util/EnumFacing;)Lnet/minecraft/util/math/BlockPos;",
                    remap = true
            ),
            remap = false
    )
    private BlockPos celeritas$reuseOffsetFluidPos(BlockPos instance, EnumFacing facing,
            IBlockState oldState, IBlockAccess world, BlockPos pos) {
        if (!(world instanceof CeleritasBlockAccess)) {
            return instance.offset(facing);
        }
        return CELERITAS$FLUID_POS.get().setPos(
                instance.getX() + facing.getXOffset(),
                instance.getY() + facing.getYOffset(),
                instance.getZ() + facing.getZOffset()
        );
    }

    @Inject(method = "getExtendedState", at = @At("RETURN"))
    private void celeritas$sealFluidState(IBlockState oldState, IBlockAccess world, BlockPos pos,
            CallbackInfoReturnable<IBlockState> cir) {
        if (cir.getReturnValue() instanceof CeleritasFluidExtendedBlockState) {
            ((CeleritasFluidExtendedBlockState)cir.getReturnValue()).seal();
        }
    }
}
