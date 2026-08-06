// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ItemRenderer.class)
public abstract class MixinItemRenderer_Shaders {
    @Redirect(
            method = "renderOverlays(F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/event/ForgeEventFactory;renderWaterOverlay(Lnet/minecraft/entity/player/EntityPlayer;F)Z",
                    remap = false
            )
    )
    private boolean celeritas$applyUnderwaterOverlayDirective(EntityPlayer player, float partialTicks) {
        boolean canceled = ForgeEventFactory.renderWaterOverlay(player, partialTicks);
        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        return canceled || pipeline != null && !pipeline.shouldRenderUnderwaterOverlay();
    }
}
