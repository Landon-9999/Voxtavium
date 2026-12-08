package org.taumc.celeritas.mixin.features.options;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.settings.GameSettings;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.WorldAntiAliasing;

@Mixin(EntityRenderer.class)
public class MixinEntityRenderer {
    @Inject(method = "updateCameraAndRender(FJ)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/shader/Framebuffer;bindFramebuffer(Z)V"))
    private void celeritas$filterWorldBeforeOverlay(float partialTicks, long nanoTime, CallbackInfo ci) {
        WorldAntiAliasing.apply(Minecraft.getMinecraft(), partialTicks);
    }

    @Inject(method = "onResourceManagerReload", at = @At("HEAD"))
    private void celeritas$releaseWorldFilter(CallbackInfo ci) {
        WorldAntiAliasing.release();
    }

    @Redirect(method = "renderRainSnow", at = @At(value = "FIELD", target = "Lnet/minecraft/client/settings/GameSettings;fancyGraphics:Z", opcode = Opcodes.GETFIELD))
    private boolean redirectGetFancyWeather(GameSettings instance) {
        return CeleritasVintage.options().quality.weatherQuality.isFancy(Minecraft.getMinecraft().gameSettings.fancyGraphics);
    }
}