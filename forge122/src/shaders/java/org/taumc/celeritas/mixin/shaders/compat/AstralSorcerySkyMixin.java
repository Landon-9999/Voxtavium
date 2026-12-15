package org.taumc.celeritas.mixin.shaders.compat;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "hellfirepvp.astralsorcery.client.sky.RenderAstralSkybox", remap = false)
public abstract class AstralSorcerySkyMixin {
    @Inject(method = "renderDefaultCelestials", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;rotate(FFFF)V", ordinal = 0,
            shift = At.Shift.AFTER, remap = true), remap = false)
    private void celeritas$beginCelestials(float partialTicks, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        if (pipeline == null) return;

        pipeline.beginVintageSkyTexturedRendering(WorldRenderingPhase.SUN);
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        if (pipeline.getSunPathRotation() != 0.0F) {
            GlStateManager.pushMatrix();
            GlStateManager.rotate(pipeline.getSunPathRotation(), 0.0F, 0.0F, 1.0F);
        }
    }

    @Inject(method = {"renderSun", "renderSolarEclipseSun"}, at = @At("HEAD"), cancellable = true)
    private void celeritas$checkSun(CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        if (pipeline != null && !pipeline.shouldRenderSun()) ci.cancel();
    }

    @Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true)
    private void celeritas$beginMoon(CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        if (pipeline == null) return;
        if (pipeline.shouldRenderMoon()) {
            pipeline.setVintageSkyPhase(WorldRenderingPhase.MOON);
        } else {
            ci.cancel();
        }
    }

    @Inject(method = "renderDefaultCelestials", at = @At(value = "INVOKE",
            target = "Lhellfirepvp/astralsorcery/client/sky/RenderAstralSkybox;renderStars(Lnet/minecraft/world/World;F)V"))
    private void celeritas$restoreStarSky(float partialTicks, CallbackInfo ci) {
        VintageIrisRenderingPipeline pipeline = celeritas$skyPipeline();
        if (pipeline == null) return;

        if (pipeline.getSunPathRotation() != 0.0F) {
            GlStateManager.popMatrix();
            GlStateManager.rotate(Minecraft.getMinecraft().world.getCelestialAngle(partialTicks) * 360.0F,
                    1.0F, 0.0F, 0.0F);
        }
        pipeline.beginVintageSkyBasicRendering(WorldRenderingPhase.STARS);
    }

    @Unique
    private static VintageIrisRenderingPipeline celeritas$skyPipeline() {
        return IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline pipeline
                ? pipeline : null;
    }
}
