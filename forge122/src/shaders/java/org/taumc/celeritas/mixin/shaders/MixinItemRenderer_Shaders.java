// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.layer.GbufferPrograms;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.VintageWorldRenderingSettings;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemBlock;
import net.minecraft.util.EnumHand;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.render.entity.SmoothEntityLight;
import org.taumc.celeritas.impl.render.entity.VanillaHeldBlockLighting;

@Mixin(ItemRenderer.class)
public abstract class MixinItemRenderer_Shaders {
    @Shadow @Final private Minecraft mc;

    @Unique
    private final SmoothEntityLight celeritas$handLight = new SmoothEntityLight();

    @WrapOperation(method = "renderItemInFirstPerson(F)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ItemRenderer;setLightmap()V"))
    private void celeritas$applySmoothHandLight(ItemRenderer renderer, Operation<Void> original,
            @Local(argsOnly = true) float partialTicks) {
        if (CeleritasVintage.options().quality.smoothEntityLighting
                && this.celeritas$handLight.sampleHand(this.mc.player, partialTicks)) {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
                    this.celeritas$handLight.blockLight(), this.celeritas$handLight.skyLight());
        } else {
            original.call(renderer);
        }
    }

    @WrapOperation(method = "renderItemSide", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;depthMask(Z)V", ordinal = 0))
    private void celeritas$keepShaderHandDepthWrites(boolean enabled, Operation<Void> original,
            @Local(argsOnly = true) ItemCameraTransforms.TransformType transform) {
        original.call(enabled || celeritas$isFirstPerson(transform)
                && VintageHandRenderer.getPhase() == VintageHandRenderer.Phase.TRANSLUCENT);
    }

    @WrapOperation(method = "renderItemSide",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/RenderItem;renderItem(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/EntityLivingBase;Lnet/minecraft/client/renderer/block/model/ItemCameraTransforms$TransformType;Z)V"))
    private void celeritas$renderHeldItemMaterial(RenderItem renderer, ItemStack stack, EntityLivingBase entity,
            ItemCameraTransforms.TransformType transform, boolean leftHand, Operation<Void> original) {
        if (!CeleritasShadersApi.getInstance().isShaderPackInUse()) {
            if (CeleritasVintage.options().quality.smoothEntityLighting
                    && celeritas$isFirstPerson(transform) && stack.getItem() instanceof ItemBlock) {
                VanillaHeldBlockLighting.render(renderer, stack, entity, transform, leftHand, original);
            } else {
                original.call(renderer, stack, entity, transform, leftHand);
            }
            return;
        }
        if (!CeleritasVintage.options().advanced.useShaderHandMaterials) {
            original.call(renderer, stack, entity, transform, leftHand);
            return;
        }
        var captured = CapturedRenderingState.INSTANCE;
        int previousItem = captured.getCurrentRenderedItem();
        int previousBlock = captured.getCurrentRenderedBlockEntity();
        int itemId = 0;
        var item = stack.getItem();
        if (item instanceof ItemBlock blockItem) {
            var state = blockItem.getBlock().getStateFromMeta(item.getMetadata(stack.getMetadata()));
            itemId = VintageWorldRenderingSettings.INSTANCE.getBlockStateIds().getOrDefault(state, 0);
            captured.setCurrentBlockEntity(1);
        } else {
            var name = item.getRegistryName();
            var ids = WorldRenderingSettings.INSTANCE.getItemIds();
            if (name != null && ids != null) {
                itemId = ids.getInt(new NamespacedId(name.getNamespace(), name.getPath()));
            }
        }
        captured.setCurrentRenderedItem(itemId);
        try {
            GbufferPrograms.runFallbackBlockEntityListener();
            GbufferPrograms.runFallbackItemListener();
            original.call(renderer, stack, entity, transform, leftHand);
        } finally {
            captured.setCurrentRenderedItem(previousItem);
            captured.setCurrentBlockEntity(previousBlock);
            GbufferPrograms.runFallbackBlockEntityListener();
            GbufferPrograms.runFallbackItemListener();
        }
    }

    @Unique
    private static boolean celeritas$isFirstPerson(ItemCameraTransforms.TransformType transform) {
        return transform == ItemCameraTransforms.TransformType.FIRST_PERSON_LEFT_HAND
                || transform == ItemCameraTransforms.TransformType.FIRST_PERSON_RIGHT_HAND;
    }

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
