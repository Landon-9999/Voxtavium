// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.layer.GbufferPrograms;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.VintageWorldRenderingSettings;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityEndPortal;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TileEntityRendererDispatcher.class)
public class MixinTileEntityRendererDispatcher_Shaders {
    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/tileentity/TileEntitySpecialRenderer;render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V"))
    private void celeritas$renderWithBlockEntityId(TileEntitySpecialRenderer<?> renderer, TileEntity blockEntity,
            double x, double y, double z, float partialTicks, int destroyStage, float alpha, Operation<Void> original) {
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!(current instanceof VintageIrisRenderingPipeline pipeline) || !pipeline.isVintageBlockEntityRendering()) {
            original.call(renderer, blockEntity, x, y, z, partialTicks, destroyStage, alpha);
            return;
        }

        int blockEntityId = 0;
        World world = blockEntity.getWorld();
        BlockPos pos = blockEntity.getPos();
        if (world != null && pos != null && world.isBlockLoaded(pos, false)) {
            blockEntityId = Math.max(0, VintageWorldRenderingSettings.INSTANCE.getBlockStateIds()
                    .getInt(world.getBlockState(pos)));
        }

        int previousId = CapturedRenderingState.INSTANCE.getCurrentRenderedBlockEntity();
        boolean sourceRendering = false;
        try {
            CapturedRenderingState.INSTANCE.setCurrentBlockEntity(blockEntityId);
            GbufferPrograms.runFallbackBlockEntityListener();
            if (!(blockEntity instanceof TileEntityEndPortal)) {
                sourceRendering = pipeline.beginVintageSourceBlockEntityRendering();
            }
            original.call(renderer, blockEntity, x, y, z, partialTicks, destroyStage, alpha);
        } finally {
            try {
                CapturedRenderingState.INSTANCE.setCurrentBlockEntity(previousId);
                GbufferPrograms.runFallbackBlockEntityListener();
            } finally {
                if (sourceRendering) {
                    pipeline.endVintageSourceBlockEntityRendering();
                }
            }
        }
    }
}
