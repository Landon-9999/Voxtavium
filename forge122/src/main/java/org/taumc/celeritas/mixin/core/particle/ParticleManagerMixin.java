/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.mixin.core.particle;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleItemPickup;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.AxisAlignedBB;
import org.embeddedt.embeddium.impl.render.viewport.Viewport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.particle.DynamicLightParticle;
import org.taumc.celeritas.impl.render.particle.ParticleLightCache;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

@Mixin(ParticleManager.class)
public class ParticleManagerMixin {
    @Unique private Viewport celeritas$particleCullingViewport;

    @Inject(method = {"renderParticles", "renderLitParticles"}, at = @At("HEAD"))
    private void celeritas$beginLightCache(Entity entity, float partialTicks, CallbackInfo ci) {
        ParticleLightCache.begin(CeleritasVintage.options().advanced.useParticleLightCache);

        this.celeritas$particleCullingViewport = null;
        if (CeleritasVintage.options().advanced.useParticleCulling) {
            CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
            if (renderer != null) {
                this.celeritas$particleCullingViewport = renderer.getParticleCullingViewport();
            }
        }
    }

    @Inject(method = {"renderParticles", "renderLitParticles"}, at = @At("RETURN"))
    private void celeritas$endLightCache(Entity entity, float partialTicks, CallbackInfo ci) {
        ParticleLightCache.end();
        this.celeritas$particleCullingViewport = null;
    }

    @Redirect(
            method = {"renderParticles", "renderLitParticles"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/particle/Particle;renderParticle(Lnet/minecraft/client/renderer/BufferBuilder;Lnet/minecraft/entity/Entity;FFFFFF)V"
            )
    )
    private void celeritas$renderVisibleParticle(Particle particle, BufferBuilder buffer, Entity entity,
                                                  float partialTicks, float rotationX, float rotationXZ,
                                                  float rotationZ, float rotationYZ, float rotationXY) {
        Viewport viewport = this.celeritas$particleCullingViewport;
        if (viewport == null || org.taumc.celeritas.impl.shaders.FbpPlacementRenderer.needsCapture(particle)
                || particle instanceof org.taumc.celeritas.impl.compat.fbp.VanillaPlacementHandoff.RetainedPlacement placement
                && placement.celeritas$hasVanillaHandoff()
                || celeritas$isVisible(viewport, particle)) {
            int dynamicLight = particle instanceof ParticleItemPickup
                    ? 0 : ((DynamicLightParticle) particle).celeritas$getDynamicLight(partialTicks);
            int previousLight = ParticleLightCache.beginParticle(dynamicLight);
            float previousX = dynamicLight != 0 ? OpenGlHelper.lastBrightnessX : 0.0F;
            float previousY = dynamicLight != 0 ? OpenGlHelper.lastBrightnessY : 0.0F;
            try {
                particle.renderParticle(buffer, entity, partialTicks, rotationX, rotationXZ,
                        rotationZ, rotationYZ, rotationXY);
            } finally {
                ParticleLightCache.endParticle(previousLight);
                if (dynamicLight != 0
                        && (OpenGlHelper.lastBrightnessX != previousX || OpenGlHelper.lastBrightnessY != previousY)) {
                    OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousX, previousY);
                }
            }
        }
    }

    @Unique
    private static boolean celeritas$isVisible(Viewport viewport, Particle particle) {
        AxisAlignedBB box = particle.getBoundingBox();
        double sizeX = box.maxX - box.minX;
        double sizeY = box.maxY - box.minY;
        double sizeZ = box.maxZ - box.minZ;
        float radius = (float) (Math.max(sizeX, Math.max(sizeY, sizeZ)) * 0.8660254D);

        return viewport.isSphereVisible(
                (box.minX + box.maxX) * 0.5D,
                (box.minY + box.maxY) * 0.5D,
                (box.minZ + box.maxZ) * 0.5D,
                radius
        );
    }
}
