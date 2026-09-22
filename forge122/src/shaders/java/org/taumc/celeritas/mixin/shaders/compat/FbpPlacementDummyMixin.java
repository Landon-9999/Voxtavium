package org.taumc.celeritas.mixin.shaders.compat;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.shaders.FbpPlacementRenderer;

@Pseudo
@Mixin(targets = "dev.redstudio.fbp.block.AnimationDummyBlock", remap = false)
public abstract class FbpPlacementDummyMixin extends Block {
    protected FbpPlacementDummyMixin(Material material) {
        super(material);
    }

    @Inject(method = "copyState", at = @At("HEAD"), remap = false, require = 0)
    private void celeritas$rememberPlacedState(BlockPos pos, IBlockState state, @Coerce Object particle, CallbackInfo ci) {
        FbpPlacementRenderer.register(this, pos, state, particle);
    }

    @Override
    public int getLightOpacity(IBlockState state, IBlockAccess access, BlockPos pos) {
        IBlockState original = FbpPlacementRenderer.lightState(this, access, pos);
        return original != null ? original.getLightOpacity(access, pos) : super.getLightOpacity(state, access, pos);
    }

    @Override
    public int getLightValue(IBlockState state, IBlockAccess access, BlockPos pos) {
        IBlockState original = FbpPlacementRenderer.lightState(this, access, pos);
        return original != null ? original.getLightValue(access, pos) : super.getLightValue(state, access, pos);
    }
}
