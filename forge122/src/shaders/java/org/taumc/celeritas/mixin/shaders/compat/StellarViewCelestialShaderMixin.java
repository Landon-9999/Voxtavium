package org.taumc.celeritas.mixin.shaders.compat;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.povstalec.stellarview.client.render.shader.CelestialShaderInstance", remap = false)
public abstract class StellarViewCelestialShaderMixin {
    @Inject(method = "use", at = @At("HEAD"))
    private void celeritas$beginCelestialShader(CallbackInfo ci) {
        if (IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline pipeline) {
            pipeline.beginVintageSkyCompatibilityRendering();
        }
    }

    @Inject(method = "clear", at = @At("RETURN"))
    private void celeritas$endCelestialShader(CallbackInfo ci) {
        if (IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline pipeline) {
            pipeline.endVintageSkyCompatibilityRendering();
        }
    }
}
