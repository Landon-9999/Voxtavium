// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.core.render;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.model.ModelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.CeleritasVintage;

@Mixin(ModelRenderer.class)
public abstract class ModelRendererTransformMixin {
    @WrapWithCondition(method = {"render", "renderWithRotation", "postRender"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;translate(FFF)V"))
    private boolean celeritas$skipIdentityTranslation(float x, float y, float z) {
        return !CeleritasVintage.options().advanced.useModelPartTransformOptimizations || x != 0.0F || y != 0.0F || z != 0.0F;
    }
}
