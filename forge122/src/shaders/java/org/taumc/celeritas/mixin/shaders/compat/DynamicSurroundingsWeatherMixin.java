package org.taumc.celeritas.mixin.shaders.compat;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "org.orecruncher.dsurround.client.renderer.weather.RenderWeather", remap = false)
public abstract class DynamicSurroundingsWeatherMixin {
    @Inject(method = "addRainParticles(Lnet/minecraft/client/renderer/EntityRenderer;)Z",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void celeritas$useVanillaRainParticles(EntityRenderer renderer,
            CallbackInfoReturnable<Boolean> cir) {
        if (IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline) {
            cir.setReturnValue(false);
        }
    }
}
