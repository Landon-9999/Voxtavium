// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.pathways.VintageHandRenderer;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RenderPlayer.class)
public class MixinRenderPlayer_Shaders {
    @Unique
    private static boolean celeritas$isSplitHandPass() {
        VintageHandRenderer.Phase phase = VintageHandRenderer.getPhase();
        return phase == VintageHandRenderer.Phase.SOLID
                || phase == VintageHandRenderer.Phase.TRANSLUCENT;
    }

    @Redirect(
            method = {"renderRightArm", "renderLeftArm"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GlStateManager;enableBlend()V"
            )
    )
    private void celeritas$beginOpaqueArmLayer() {
        if (celeritas$isSplitHandPass()) {
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
        } else {
            GlStateManager.enableBlend();
        }
    }

    @Inject(
            method = {"renderRightArm", "renderLeftArm"},
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/ModelRenderer;render(F)V",
                    ordinal = 1
            )
    )
    private void celeritas$beginTranslucentSleeveLayer(AbstractClientPlayer player, CallbackInfo ci) {
        if (!celeritas$isSplitHandPass()) {
            return;
        }

        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO);
        GlStateManager.disableCull();
    }
}
