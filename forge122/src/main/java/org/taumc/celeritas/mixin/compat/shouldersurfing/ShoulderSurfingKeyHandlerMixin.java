// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.mixin.compat.shouldersurfing;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.compat.shouldersurfing.ShoulderSurfingCompat;

@Pseudo
@Mixin(targets = "com.teamderpy.shouldersurfing.client.KeyHandler", remap = false)
public abstract class ShoulderSurfingKeyHandlerMixin {
    @Unique
    private static Object celeritas$perspectiveBeforeInput;

    @Inject(method = "onInput", at = @At("HEAD"), remap = false, require = 0)
    private static void celeritas$capturePerspectiveBeforeInput(CallbackInfo ci) {
        celeritas$perspectiveBeforeInput = ShoulderSurfingCompat.capturePerspective();
    }

    @Inject(method = "onInput", at = @At("RETURN"), remap = false, require = 0)
    private static void celeritas$recordHandledPerspectiveCycle(CallbackInfo ci) {
        Object perspectiveAfterInput = ShoulderSurfingCompat.capturePerspective();
        if (celeritas$perspectiveBeforeInput != null
                && celeritas$perspectiveBeforeInput != perspectiveAfterInput) {
            ShoulderSurfingCompat.recordHandledPerspectiveCycle();
        }
        celeritas$perspectiveBeforeInput = null;
    }
}
