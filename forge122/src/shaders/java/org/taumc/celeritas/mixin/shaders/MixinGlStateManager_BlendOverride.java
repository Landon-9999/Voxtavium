package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.gl.blending.BlendModeStorage;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public class MixinGlStateManager_BlendOverride {
    @Inject(method = "disableBlend", at = @At("HEAD"), cancellable = true)
    private static void celeritas$deferDisableBlend(CallbackInfo ci) {
        if (BlendModeStorage.isBlendLocked()) {
            BlendModeStorage.deferBlendModeToggle(false);
            ci.cancel();
        }
    }

    @Inject(method = "enableBlend", at = @At("HEAD"), cancellable = true)
    private static void celeritas$deferEnableBlend(CallbackInfo ci) {
        if (BlendModeStorage.isBlendLocked()) {
            BlendModeStorage.deferBlendModeToggle(true);
            ci.cancel();
        }
    }

    @Inject(method = "blendFunc(II)V", at = @At("HEAD"), cancellable = true)
    private static void celeritas$deferBlendFunc(int srcRgb, int dstRgb, CallbackInfo ci) {
        if (BlendModeStorage.isBlendLocked()) {
            BlendModeStorage.deferBlendFunc(srcRgb, dstRgb, srcRgb, dstRgb);
            ci.cancel();
        }
    }

    @Inject(method = "tryBlendFuncSeparate(IIII)V", at = @At("HEAD"), cancellable = true)
    private static void celeritas$deferBlendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha, CallbackInfo ci) {
        if (BlendModeStorage.isBlendLocked()) {
            BlendModeStorage.deferBlendFunc(srcRgb, dstRgb, srcAlpha, dstAlpha);
            ci.cancel();
        }
    }
}
