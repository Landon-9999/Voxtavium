// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.model.SrpGpuBatch;

@Mixin(Minecraft.class)
public abstract class SrpBatchLifecycleMixin {
    @Inject(method = "runGameLoop", at = @At("HEAD"))
    private void celeritas$maintainModelBatches(CallbackInfo ci) {
        SrpGpuBatch.maintain();
    }

    @Inject(method = {"refreshResources", "shutdownMinecraftApplet"}, at = @At("HEAD"))
    private void celeritas$releaseModelBatches(CallbackInfo ci) {
        SrpGpuBatch.release();
    }
}
