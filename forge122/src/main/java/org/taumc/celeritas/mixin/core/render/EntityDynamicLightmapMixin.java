package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.renderer.OpenGlHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.taumc.celeritas.impl.render.entity.EntityDynamicLighting;

@Mixin(OpenGlHelper.class)
public abstract class EntityDynamicLightmapMixin {
    @ModifyVariable(method = "setLightmapTextureCoords", at = @At("HEAD"), argsOnly = true, index = 1)
    private static float celeritas$lightEntityReceiver(float blockLight, int textureUnit, float x, float y) {
        return EntityDynamicLighting.mergeBlockLight(textureUnit, blockLight);
    }
}
