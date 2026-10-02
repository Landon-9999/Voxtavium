package org.taumc.celeritas.mixin.core.render;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(EntityRenderer.class)
public abstract class EntityEyesFogShaderMixin {
    @ModifyVariable(method = "setupFogColor(Z)V", at = @At("RETURN"), argsOnly = true, index = 1)
    private boolean celeritas$selectEntityEyesFog(boolean blackFog) {
        var active = IrisCommon.getPipelineManager().getPipelineNullable();
        if (active instanceof VintageIrisRenderingPipeline pipeline) {
            pipeline.setVintageEntityEyesRendering(blackFog);
        }
        return blackFog;
    }
}
