package org.taumc.celeritas.mixin.shaders.statelisteners;

import net.irisshaders.iris.gl.state.StateUpdateNotifiers;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GlStateManager.class)
public class MixinGlStateManager_Fog {
    @Unique
    private static Runnable celeritas$fogStartListener;

    @Unique
    private static Runnable celeritas$fogEndListener;

    static {
        StateUpdateNotifiers.fogStartNotifier = listener -> celeritas$fogStartListener = listener;
        StateUpdateNotifiers.fogEndNotifier = listener -> celeritas$fogEndListener = listener;
    }

    @Inject(method = "setFogStart", at = @At("RETURN"))
    private static void celeritas$notifyFogStart(float start, CallbackInfo ci) {
        if (celeritas$fogStartListener != null) {
            celeritas$fogStartListener.run();
        }
    }

    @Inject(method = "setFogEnd", at = @At("RETURN"))
    private static void celeritas$notifyFogEnd(float end, CallbackInfo ci) {
        if (celeritas$fogEndListener != null) {
            celeritas$fogEndListener.run();
        }
    }
}
