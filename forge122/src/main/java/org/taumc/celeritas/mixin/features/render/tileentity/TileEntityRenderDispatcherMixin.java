package org.taumc.celeritas.mixin.features.render.tileentity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityPiston;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.light.DynamicLighting;
import org.taumc.celeritas.impl.render.terrain.BlockEntityLighting;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

@Mixin(TileEntityRendererDispatcher.class)
public class TileEntityRenderDispatcherMixin {
    /**
     * @author embeddedt
     * @reason Allow some invalid TEs to still be rendered. Modern vanilla
     * versions do this for all TEs, but we cannot do that here as mods may rely on their TESR not being invoked
     * when the TE is invalid.
     */
    @WrapOperation(method = "getRenderer(Lnet/minecraft/tileentity/TileEntity;)Lnet/minecraft/client/renderer/tileentity/TileEntitySpecialRenderer;", at = @At(value = "INVOKE", target = "Lnet/minecraft/tileentity/TileEntity;isInvalid()Z"))
    private boolean allowSomeInvalidTESRs(TileEntity te, Operation<Boolean> original) {
        if (te instanceof TileEntityPiston) {
            // Pistons invalidate their TE before the chunk renderer has finished the chunk update
            return false;
        }
        return original.call(te);
    }

    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntity;FI)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderHelper;enableStandardItemLighting()V"))
    private void celeritas$enableBlockEntityLights(Operation<Void> original, @Local(argsOnly = true) TileEntity entity) {
        BlockEntityLighting.enable(entity, original);
    }

    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntity;FI)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;getCombinedLight(Lnet/minecraft/util/math/BlockPos;I)I"))
    private int celeritas$lightBlockEntity(World world, BlockPos pos, int minimumLight, Operation<Integer> original) {
        int packedLight = original.call(world, pos, minimumLight);
        return DynamicLighting.getCombinedLight(world,
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, packedLight);
    }

    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/tileentity/TileEntitySpecialRenderer;render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V"))
    private void celeritas$renderLitBlockEntity(TileEntitySpecialRenderer<?> renderer, TileEntity blockEntity,
            double x, double y, double z, float partialTicks, int destroyStage, float alpha, Operation<Void> original) {
        int token = DynamicLighting.beginLightQueries(blockEntity.getWorld());
        boolean previous = EmissiveTextures.beginTileModel(destroyStage);
        try {
            original.call(renderer, blockEntity, x, y, z, partialTicks, destroyStage, alpha);
        } finally {
            EmissiveTextures.setRenderingTileModel(previous);
            DynamicLighting.endLightQueries(token);
        }
    }

    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/tileentity/TileEntitySpecialRenderer;renderTileEntityFast(Lnet/minecraft/tileentity/TileEntity;DDDFIFLnet/minecraft/client/renderer/BufferBuilder;)V"))
    private void celeritas$renderLitFastBlockEntity(TileEntitySpecialRenderer<?> renderer, TileEntity blockEntity,
            double x, double y, double z, float partialTicks, int destroyStage, float alpha, BufferBuilder buffer,
            Operation<Void> original) {
        int token = DynamicLighting.beginLightQueries(blockEntity.getWorld());
        boolean previous = EmissiveTextures.setRenderingTileModel(false);
        try {
            original.call(renderer, blockEntity, x, y, z, partialTicks, destroyStage, alpha, buffer);
        } finally {
            EmissiveTextures.setRenderingTileModel(previous);
            DynamicLighting.endLightQueries(token);
        }
    }
}
