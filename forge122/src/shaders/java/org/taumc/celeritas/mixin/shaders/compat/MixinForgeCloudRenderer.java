package org.taumc.celeritas.mixin.shaders.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.VintageVanillaRenderingPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.CloudRenderer;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.cloud.CloudTwilight;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = CloudRenderer.class, remap = false)
public class MixinForgeCloudRenderer {
    @Unique
    private DynamicTexture celeritas$lastCloudColorTexture;

    @Unique
    private int celeritas$lastCloudColor;

    @Inject(method = "render(IF)Z", at = @At("HEAD"), cancellable = true)
    private void celeritas$useRenderGlobalClouds(CallbackInfoReturnable<Boolean> cir) {
        var pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (pipeline instanceof VintageIrisRenderingPipeline
                || (pipeline instanceof VintageVanillaRenderingPipeline && CeleritasVintage.options().quality.useFastCloudCache
                    && OpenGlHelper.useVbo() && Minecraft.getMinecraft().gameSettings.shouldRenderClouds() == 2)) {
            cir.setReturnValue(false);
        }
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/WorldProvider;getCloudHeight()F", remap = true), remap = false)
    private float celeritas$adjustCloudHeight(float height) {
        return CeleritasVintage.options().quality.getCloudHeight(height);
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/WorldClient;getCloudColour(F)Lnet/minecraft/util/math/Vec3d;", remap = true), remap = false)
    private Vec3d celeritas$tintTwilightClouds(Vec3d base, int cloudTicks, float partialTicks) {
        return CloudTwilight.ambient(base, partialTicks);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/DynamicTexture;updateDynamicTexture()V", remap = true),
            remap = false)
    private void celeritas$uploadChangedCloudColor(DynamicTexture texture) {
        if (!CeleritasVintage.options().quality.useFastCloudCache
                || !(IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageVanillaRenderingPipeline)) {
            this.celeritas$lastCloudColorTexture = null;
            texture.updateDynamicTexture();
            return;
        }

        int color = texture.getTextureData()[0];
        if (texture != this.celeritas$lastCloudColorTexture || color != this.celeritas$lastCloudColor) {
            texture.updateDynamicTexture();
            this.celeritas$lastCloudColorTexture = texture;
            this.celeritas$lastCloudColor = color;
        }
    }
}
