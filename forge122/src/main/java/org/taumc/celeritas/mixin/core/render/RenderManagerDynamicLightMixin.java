package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.entity.EntityDynamicLighting;

@Mixin(RenderManager.class)
public abstract class RenderManagerDynamicLightMixin {
    @WrapOperation(method = "renderEntityStatic", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderEntity(Lnet/minecraft/entity/Entity;DDDFFZ)V"))
    private void celeritas$lightEntity(RenderManager renderer, Entity entity, double x, double y, double z,
            float yaw, float partialTicks, boolean hideDebugBox, Operation<Void> original) {
        int previous = EntityDynamicLighting.begin(entity, partialTicks);
        try {
            EntityDynamicLighting.applyLightmap();
            original.call(renderer, entity, x, y, z, yaw, partialTicks, hideDebugBox);
        } finally {
            EntityDynamicLighting.end(previous);
        }
    }

    @WrapOperation(method = "renderMultipass", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/Render;renderMultipass(Lnet/minecraft/entity/Entity;DDDFF)V"))
    private void celeritas$lightMultipass(Render<Entity> renderer, Entity entity, double x, double y, double z,
            float yaw, float partialTicks, Operation<Void> original) {
        int previous = EntityDynamicLighting.begin(entity, partialTicks);
        try {
            EntityDynamicLighting.applyLightmap();
            original.call(renderer, entity, x, y, z, yaw, partialTicks);
        } finally {
            EntityDynamicLighting.end(previous);
        }
    }
}
