package org.taumc.celeritas.mixin.core.particle;

import net.minecraft.client.renderer.OpenGlHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.taumc.celeritas.impl.render.particle.ParticleLightCache;

@Mixin(OpenGlHelper.class)
public class ParticleLightmapMixin {
    @ModifyVariable(method = "setLightmapTextureCoords", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private static float celeritas$lightParticle(float blockLight, int textureUnit, float originalBlockLight, float skyLight) {
        int dynamicLight = ParticleLightCache.getDynamicLight();
        return textureUnit == OpenGlHelper.lightmapTexUnit && dynamicLight != 0
                ? Math.max(blockLight, dynamicLight) : blockLight;
    }
}
