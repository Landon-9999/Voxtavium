package org.taumc.celeritas.mixin.shaders.compat;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.world.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.render.sky.custom.CustomSkyRenderer;

@Pseudo
@Mixin(targets = "net.povstalec.stellarview.client.resourcepack.ViewCenter", remap = false)
public abstract class StellarViewCenterMixin {
    @Inject(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/povstalec/stellarview/client/render/level/util/StellarViewSkyEffects;buildSkyDisc(Lnet/minecraft/client/renderer/BufferBuilder;F)V",
            ordinal = 0))
    private void celeritas$beginSky(CallbackInfoReturnable<Boolean> cir) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        if (pipeline != null) pipeline.beginVintageSkyBasicRendering(WorldRenderingPhase.SKY);
    }

    @Inject(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/povstalec/stellarview/client/render/level/util/StellarViewSkyEffects;renderSunrise(Lnet/minecraft/client/multiplayer/WorldClient;FLnet/minecraft/client/renderer/Tessellator;)V"))
    private void celeritas$beginSunrise(CallbackInfoReturnable<Boolean> cir) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        if (pipeline != null) pipeline.beginVintageSkyBasicRendering(WorldRenderingPhase.SUNSET);
    }

    @Inject(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/povstalec/stellarview/client/resourcepack/ViewCenter;renderSkybox(Lnet/minecraft/client/multiplayer/WorldClient;FLorg/lwjgl/util/vector/Matrix4f;Lnet/minecraft/client/renderer/Tessellator;)Z"))
    private void celeritas$beginSkyboxes(CallbackInfoReturnable<Boolean> cir) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        if (pipeline != null) pipeline.beginVintageSkyTexturedRendering(WorldRenderingPhase.CUSTOM_SKY);
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
    }

    @Inject(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/povstalec/stellarview/client/resourcepack/ViewCenter;renderSkybox(Lnet/minecraft/client/multiplayer/WorldClient;FLorg/lwjgl/util/vector/Matrix4f;Lnet/minecraft/client/renderer/Tessellator;)Z",
            shift = At.Shift.AFTER))
    private void celeritas$renderPackSky(CallbackInfoReturnable<Boolean> cir) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        try {
            if (CustomSkyRenderer.hasLayers()) {
                CustomSkyRenderer.render(Minecraft.getMinecraft().world.provider.getDimensionType() == DimensionType.THE_END);
            }
        } finally {
            if (pipeline != null) pipeline.setVintageSkyPhase(WorldRenderingPhase.SKY);
        }
    }

    @Inject(method = "renderSky", at = @At(value = "INVOKE",
            target = "Lnet/povstalec/stellarview/client/render/level/util/StellarViewSkyEffects;buildSkyDisc(Lnet/minecraft/client/renderer/BufferBuilder;F)V",
            ordinal = 1))
    private void celeritas$beginVoid(CallbackInfoReturnable<Boolean> cir) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        if (pipeline != null) pipeline.beginVintageSkyBasicRendering(WorldRenderingPhase.VOID);
    }

    @Unique
    private static VintageIrisRenderingPipeline celeritas$skyPipeline() {
        return IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline pipeline
                ? pipeline : null;
    }
}
