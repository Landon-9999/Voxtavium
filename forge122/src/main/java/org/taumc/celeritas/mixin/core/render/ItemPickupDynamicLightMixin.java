package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleItemPickup;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.entity.EntityDynamicLighting;
import org.taumc.celeritas.impl.render.entity.SmoothEntityLight;

@Mixin(ParticleItemPickup.class)
public abstract class ItemPickupDynamicLightMixin {
    @Unique
    private static final SmoothEntityLight celeritas$pickupLight = new SmoothEntityLight();

    @WrapOperation(method = "renderParticle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderEntity(Lnet/minecraft/entity/Entity;DDDFFZ)V"))
    private void celeritas$lightAnimatedPickup(RenderManager renderer, Entity entity, double x, double y, double z,
            float yaw, float partialTicks, boolean hideDebugBox, Operation<Void> original) {
        float previousX = OpenGlHelper.lastBrightnessX;
        float previousY = OpenGlHelper.lastBrightnessY;
        double worldX = x + Particle.interpPosX;
        double worldY = y + Particle.interpPosY;
        double worldZ = z + Particle.interpPosZ;
        int previous = EntityDynamicLighting.begin(entity, worldX, worldY, worldZ);
        boolean active = EntityDynamicLighting.isActive();
        boolean smoothed = false;
        try {
            smoothed = entity instanceof EntityItem && CeleritasVintage.options().quality.smoothEntityLighting
                    && !ShadowRenderingState.areShadowsCurrentlyBeingRendered() && !entity.isBurning()
                    && celeritas$pickupLight.samplePickup(entity, worldX, worldY, worldZ);
            if (smoothed) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
                        celeritas$pickupLight.blockLight(), celeritas$pickupLight.skyLight());
            } else {
                EntityDynamicLighting.applyLightmap();
            }
            original.call(renderer, entity, x, y, z, yaw, partialTicks, hideDebugBox);
        } finally {
            EntityDynamicLighting.end(previous);
            if ((active || smoothed) && (OpenGlHelper.lastBrightnessX != previousX || OpenGlHelper.lastBrightnessY != previousY)) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousX, previousY);
            }
        }
    }
}
