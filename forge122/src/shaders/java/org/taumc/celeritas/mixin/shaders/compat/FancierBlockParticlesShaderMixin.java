package org.taumc.celeritas.mixin.shaders.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "dev.redstudio.fbp.renderer.CubeBatchRenderer", remap = false)
public abstract class FancierBlockParticlesShaderMixin {
    @WrapOperation(method = "endBatch(Ldev/redstudio/fbp/renderer/RenderType;Lnet/minecraft/client/renderer/BufferBuilder;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/WorldVertexBufferUploader;draw(Lnet/minecraft/client/renderer/BufferBuilder;)V",
                    remap = true), remap = false, require = 0)
    private static void celeritas$renderParticleBatch(WorldVertexBufferUploader uploader, BufferBuilder buffer,
            Operation<Void> original) {
        if (!(IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline pipeline)
                || !pipeline.beginVintageParticleBatchRendering()) {
            original.call(uploader, buffer);
            return;
        }

        try {
            original.call(uploader, buffer);
        } finally {
            pipeline.endVintageParticleRendering();
        }
    }
}
