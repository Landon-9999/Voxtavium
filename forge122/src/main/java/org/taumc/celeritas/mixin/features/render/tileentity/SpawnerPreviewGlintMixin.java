// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.features.render.tileentity;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.tileentity.TileEntityMobSpawnerRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.terrain.SpawnerPreviewGlint;

@Mixin(TileEntityMobSpawnerRenderer.class)
public class SpawnerPreviewGlintMixin {
    @WrapOperation(method = "renderMob", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RenderManager;renderEntity(Lnet/minecraft/entity/Entity;DDDFFZ)V"))
    private static void celeritas$renderWithoutPreviewGlint(RenderManager renderer, Entity entity,
            double x, double y, double z, float yaw, float partialTicks, boolean debug, Operation<Void> original) {
        if (!CeleritasVintage.options().advanced.useSpawnerPreviewOptimizations) {
            original.call(renderer, entity, x, y, z, yaw, partialTicks, debug);
            return;
        }
        boolean previous = SpawnerPreviewGlint.begin();
        try {
            original.call(renderer, entity, x, y, z, yaw, partialTicks, debug);
        } finally {
            SpawnerPreviewGlint.end(previous);
        }
    }
}
