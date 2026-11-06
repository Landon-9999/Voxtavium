package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleItemPickup;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.entity.EntityDynamicLighting;

@Mixin(ParticleItemPickup.class)
public abstract class ItemPickupDynamicLightMixin {
    @WrapOperation(method = "renderParticle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderEntity(Lnet/minecraft/entity/Entity;DDDFFZ)V"))
    private void celeritas$lightAnimatedPickup(RenderManager renderer, Entity entity, double x, double y, double z,
            float yaw, float partialTicks, boolean hideDebugBox, Operation<Void> original) {
        float previousX = OpenGlHelper.lastBrightnessX;
        float previousY = OpenGlHelper.lastBrightnessY;
        int previous = EntityDynamicLighting.begin(entity,
                x + Particle.interpPosX, y + Particle.interpPosY, z + Particle.interpPosZ);
        boolean active = EntityDynamicLighting.isActive();
        try {
            EntityDynamicLighting.applyLightmap();
            original.call(renderer, entity, x, y, z, yaw, partialTicks, hideDebugBox);
        } finally {
            EntityDynamicLighting.end(previous);
            if (active && (OpenGlHelper.lastBrightnessX != previousX || OpenGlHelper.lastBrightnessY != previousY)) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousX, previousY);
            }
        }
    }
}
