package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.taumc.celeritas.impl.render.entity.EntityDynamicLighting;

@Mixin(RenderManager.class)
public abstract class RenderManagerDynamicLightMixin {
    @WrapMethod(method = "renderEntityStatic")
    private void celeritas$lightEntity(Entity entity, float partialTicks, boolean hideDebugBox, Operation<Void> original) {
        float previousX = OpenGlHelper.lastBrightnessX;
        float previousY = OpenGlHelper.lastBrightnessY;
        int previous = EntityDynamicLighting.begin(entity, partialTicks);
        boolean restoreLightmap = previous > 0 || EntityDynamicLighting.isActive();
        try {
            original.call(entity, partialTicks, hideDebugBox);
        } finally {
            EntityDynamicLighting.end(previous);
            if (restoreLightmap && (OpenGlHelper.lastBrightnessX != previousX || OpenGlHelper.lastBrightnessY != previousY)) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousX, previousY);
            }
        }
    }

    @WrapMethod(method = "renderMultipass")
    private void celeritas$lightMultipass(Entity entity, float partialTicks, Operation<Void> original) {
        float previousX = OpenGlHelper.lastBrightnessX;
        float previousY = OpenGlHelper.lastBrightnessY;
        int previous = EntityDynamicLighting.begin(entity, partialTicks);
        boolean restoreLightmap = previous > 0 || EntityDynamicLighting.isActive();
        try {
            original.call(entity, partialTicks);
        } finally {
            EntityDynamicLighting.end(previous);
            if (restoreLightmap && (OpenGlHelper.lastBrightnessX != previousX || OpenGlHelper.lastBrightnessY != previousY)) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousX, previousY);
            }
        }
    }
}
