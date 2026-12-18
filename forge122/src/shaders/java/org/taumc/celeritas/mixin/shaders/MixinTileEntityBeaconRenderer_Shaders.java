// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntityBeaconRenderer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;

@Mixin(TileEntityBeaconRenderer.class)
public class MixinTileEntityBeaconRenderer_Shaders {
    @ModifyArg(method = "renderBeamSegment(DDDDDDII[FDD)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;depthMask(Z)V", ordinal = 0))
    private static boolean celeritas$innerBeamDepth(boolean vanilla) {
        if (!CommonShadowRenderer.ACTIVE
                && IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline pipeline) {
            return pipeline.shouldWriteBeaconBeamDepth(vanilla);
        }
        return vanilla;
    }

    @WrapOperation(method = "renderBeamSegment(DDDDDDII[FDD)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Tessellator;draw()V"))
    private static void celeritas$drawWithBeaconProgram(Tessellator tessellator, Operation<Void> original) {
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!(current instanceof VintageIrisRenderingPipeline pipeline)) {
            original.call(tessellator);
            return;
        }

        int previousAlphaState = pipeline.beginVintageBeaconBeamRendering();
        try {
            original.call(tessellator);
        } finally {
            pipeline.endVintageBeaconBeamRendering(previousAlphaState);
        }
    }

    @Inject(method = "renderBeacon(DDDDDLjava/util/List;D)V", at = @At("HEAD"), cancellable = true)
    private void celeritas$prepareBeacon(CallbackInfo ci) {
        if (CommonShadowRenderer.ACTIVE) {
            if (CeleritasVintage.options().advanced.useShadowBeamSuppression) {
                ci.cancel();
            }
        } else if (!(IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline)) {
            celeritas$prepareBeamTexture();
        }
    }

    @Unique
    private static void celeritas$prepareBeamTexture() {
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        GL13.glActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.enableTexture2D();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GlStateManager.glTexEnvi(GL11.GL_TEXTURE_ENV, GL11.GL_TEXTURE_ENV_MODE, GL11.GL_MODULATE);
        GlStateManager.textureState[0].textureName = 0;
    }

    @Inject(method = "renderBeamSegment(DDDDDDII[FDD)V", at = @At("HEAD"), cancellable = true)
    private static void celeritas$skipShadowBeamSegment(CallbackInfo ci) {
        if (CommonShadowRenderer.ACTIVE && CeleritasVintage.options().advanced.useShadowBeamSuppression) {
            ci.cancel();
        }
    }
}
