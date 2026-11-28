// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.layer.GbufferPrograms;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.materialmap.VintageWorldRenderingSettings;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.vertices.VintageFastBlockEntityBuffer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityEndPortal;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.shaders.FastBlockEntityIds;

@Mixin(TileEntityRendererDispatcher.class)
public class MixinTileEntityRendererDispatcher_Shaders {
    @WrapOperation(method = "preDrawBatch", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/BufferBuilder;begin(ILnet/minecraft/client/renderer/vertex/VertexFormat;)V"))
    private void celeritas$beginFastIdBatch(BufferBuilder buffer, int mode, VertexFormat format, Operation<Void> original) {
        original.call(buffer, mode, format);
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        if (mode == 7 && format.equals(DefaultVertexFormats.BLOCK)
                && current instanceof VintageIrisRenderingPipeline pipeline && pipeline.canRenderVintageFastBlockEntities()) {
            ((VintageFastBlockEntityBuffer) buffer).celeritas$getFastBlockEntityIds().begin();
        }
    }

    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/tileentity/TileEntitySpecialRenderer;renderTileEntityFast(Lnet/minecraft/tileentity/TileEntity;DDDFIFLnet/minecraft/client/renderer/BufferBuilder;)V"))
    private void celeritas$captureFastBlockEntityId(TileEntitySpecialRenderer<?> renderer, TileEntity blockEntity,
            double x, double y, double z, float partialTicks, int destroyStage, float alpha, BufferBuilder buffer,
            Operation<Void> original) {
        FastBlockEntityIds ids = ((VintageFastBlockEntityBuffer) buffer).celeritas$getFastBlockEntityIds();
        int id = 0;
        World world = blockEntity.getWorld();
        BlockPos pos = blockEntity.getPos();
        if (ids.isValid(buffer.getVertexCount()) && world != null && pos != null && world.isBlockLoaded(pos, false)) {
            id = Math.max(0, VintageWorldRenderingSettings.INSTANCE.getBlockStateIds().getInt(world.getBlockState(pos)));
        }
        int previous = ids.setCurrentId(id);
        try {
            original.call(renderer, blockEntity, x, y, z, partialTicks, destroyStage, alpha, buffer);
        } finally {
            ids.setCurrentId(previous);
        }
    }

    @WrapOperation(method = "drawBatch", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Tessellator;draw()V"))
    private void celeritas$drawFastIdBatch(Tessellator tessellator, Operation<Void> original) {
        BufferBuilder buffer = tessellator.getBuffer();
        FastBlockEntityIds ids = ((VintageFastBlockEntityBuffer) buffer).celeritas$getFastBlockEntityIds();
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        boolean active = false;
        try {
            if (buffer.getVertexCount() > 0 && buffer.getDrawMode() == 7
                    && buffer.getVertexFormat().equals(DefaultVertexFormats.BLOCK)
                    && ids.isValid(buffer.getVertexCount())
                    && current instanceof VintageIrisRenderingPipeline pipeline) {
                active = pipeline.beginVintageFastBlockEntityRendering(ids.uploadBuffer());
            }
            original.call(tessellator);
        } finally {
            ids.reset();
            if (active) {
                ((VintageIrisRenderingPipeline) current).endVintageFastBlockEntityRendering();
            }
        }
    }

    @WrapOperation(method = "render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/tileentity/TileEntitySpecialRenderer;render(Lnet/minecraft/tileentity/TileEntity;DDDFIF)V"))
    private void celeritas$renderWithBlockEntityId(TileEntitySpecialRenderer<?> renderer, TileEntity blockEntity,
            double x, double y, double z, float partialTicks, int destroyStage, float alpha, Operation<Void> original) {
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        if (destroyStage >= 0 && current instanceof VintageIrisRenderingPipeline damagePipeline
                && !ShadowRenderingState.areShadowsCurrentlyBeingRendered() && damagePipeline.beginVintageDamagedBlockRendering()) {
            try {
                original.call(renderer, blockEntity, x, y, z, partialTicks, destroyStage, alpha);
            } finally {
                damagePipeline.endVintageDamagedBlockRendering();
            }
            return;
        }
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
