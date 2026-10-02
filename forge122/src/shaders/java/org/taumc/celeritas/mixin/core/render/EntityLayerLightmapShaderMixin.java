package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.renderer.OpenGlHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.taumc.celeritas.impl.shaders.EntityLayerShaderState;

@Mixin(OpenGlHelper.class)
public abstract class EntityLayerLightmapShaderMixin {
    @ModifyVariable(method = "setLightmapTextureCoords", at = @At("RETURN"), argsOnly = true, index = 1)
    private static float celeritas$trackLayerLightmap(float value, int unit, float x, float y) {
        EntityLayerShaderState.lightmapChanged(unit, value, y);
        return value;
    }
}
