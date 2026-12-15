package org.taumc.celeritas.mixin.core.render;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL13;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.taumc.celeritas.impl.shaders.EntityLayerShaderState;

@Mixin(OpenGlHelper.class)
public abstract class EntityLayerLightmapShaderMixin {
    @ModifyVariable(method = "setLightmapTextureCoords", at = @At("RETURN"), argsOnly = true, index = 1)
    private static float celeritas$trackLayerLightmap(float value, int unit, float x, float y) {
        if ((value > 240.0F || y > 240.0F) && unit == OpenGlHelper.lightmapTexUnit
                && IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline) {
            GL13.glMultiTexCoord2f(unit, Math.min(value, 240.0F), Math.min(y, 240.0F));
        }
        EntityLayerShaderState.lightmapChanged(unit, value, y);
        return value;
    }
}
