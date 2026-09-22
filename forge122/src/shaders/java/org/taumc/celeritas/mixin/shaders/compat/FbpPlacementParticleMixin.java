package org.taumc.celeritas.mixin.shaders.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BlockModelRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.shaders.FbpPlacementRenderer;
import org.taumc.celeritas.impl.compat.fbp.PlacementBlockAccess;

@Pseudo
@Mixin(targets = "dev.redstudio.fbp.particles.FBPParticleBlock", remap = false)
public abstract class FbpPlacementParticleMixin implements FbpPlacementRenderer.AnimatedPlacement {
    @Shadow public BlockPos blockPos;
    @Shadow IBlockState blockState;

    @Override
    public BlockPos celeritas$getPlacementPos() {
        return this.blockPos;
    }

    @WrapOperation(method = {"renderParticle", "func_180434_a"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/BlockModelRenderer;renderModelSmooth(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/client/renderer/block/model/IBakedModel;Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/client/renderer/BufferBuilder;ZJ)Z",
                    remap = true), remap = false, require = 0)
    private boolean celeritas$samplePlacementLighting(BlockModelRenderer renderer, IBlockAccess world,
            IBakedModel model, IBlockState state, BlockPos pos, BufferBuilder buffer, boolean checkSides,
            long seed, Operation<Boolean> original) {
        if (FbpPlacementRenderer.enabled()) {
            return renderer.renderModel(new PlacementBlockAccess(world, pos, state), model, state, pos, buffer, checkSides, seed);
        }
        return original.call(renderer, world, model, state, pos, buffer, checkSides, seed);
    }

    @WrapOperation(method = {"renderParticle", "func_180434_a"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()V",
                    ordinal = 1, remap = true), remap = false, require = 0)
    private void celeritas$capturePlacement(Tessellator tessellator, Operation<Void> original) {
        if (!FbpPlacementRenderer.capture(this, this.blockPos, this.blockState, tessellator.getBuffer())) {
            original.call(tessellator);
        }
    }

    @WrapOperation(method = {"renderParticle", "func_180434_a", "onUpdate", "func_189213_a"},
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/multiplayer/WorldClient;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/IBlockState;I)Z",
                    remap = true), remap = false, require = 0)
    private boolean celeritas$trackTerrainHandoff(WorldClient world, BlockPos pos, IBlockState state, int flags,
            Operation<Boolean> original) {
        FbpPlacementRenderer.beforeRestore(this, pos, state);
        boolean changed = original.call(world, pos, state, flags);
        FbpPlacementRenderer.afterRestore(this, pos, state, changed);
        return changed;
    }
}
