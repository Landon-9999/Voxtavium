package org.taumc.celeritas.mixin.core.particle;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.fbp.FbpEmissiveBatch;

@Pseudo
@Mixin(targets = "dev.redstudio.fbp.renderer.CubeBatchRenderer", remap = false)
public abstract class FbpEmissiveBatchMixin {
    @Shadow @Final private static WorldVertexBufferUploader VBO_UPLOADER;

    @ModifyReturnValue(method = "getBuffer", at = @At("RETURN"), require = 0)
    private static BufferBuilder celeritas$selectCubeBuffer(BufferBuilder buffer) {
        return FbpEmissiveBatch.select(buffer);
    }

    @Inject(method = "endBatch(Ldev/redstudio/fbp/renderer/RenderType;Lnet/minecraft/client/renderer/BufferBuilder;)V",
            at = @At(value = "INVOKE", target = "Ldev/redstudio/fbp/renderer/RenderType;clearRenderState()V"), require = 0)
    private static void celeritas$drawEmissiveCubes(CallbackInfo ci, @Local(argsOnly = true) BufferBuilder buffer) {
        BufferBuilder overlay = FbpEmissiveBatch.finish(buffer);
        if (overlay == null) return;
        RenderHelper.disableStandardItemLighting();
        VBO_UPLOADER.draw(overlay);
    }
}
