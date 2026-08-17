// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumHand;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
public abstract class MixinItemRenderer_Shaders {
    @Redirect(
            method = "renderItemInFirstPerson(F)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/client/ForgeHooksClient;renderSpecificFirstPersonHand(Lnet/minecraft/util/EnumHand;FFFFLnet/minecraft/item/ItemStack;)Z",
                    remap = false
            )
    )
    private boolean celeritas$routeForgeFirstPersonHand(EnumHand hand, float partialTicks, float pitch,
            float swingProgress, float equipProgress, ItemStack stack) {
        return !VintageHandRenderer.shouldRender(stack)
                || ForgeHooksClient.renderSpecificFirstPersonHand(
                        hand, partialTicks, pitch, swingProgress, equipProgress, stack);
    }

    @Inject(
            method = "renderItemInFirstPerson(Lnet/minecraft/client/entity/AbstractClientPlayer;FFLnet/minecraft/util/EnumHand;FLnet/minecraft/item/ItemStack;F)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void celeritas$routeVanillaFirstPersonHand(AbstractClientPlayer player, float partialTicks, float pitch,
            EnumHand hand, float swingProgress, ItemStack stack, float equipProgress, CallbackInfo ci) {
        if (!VintageHandRenderer.shouldRender(stack)) {
            ci.cancel();
        }
    }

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
