package org.taumc.celeritas.mixin.shaders;

// SPDX-License-Identifier: LGPL-3.0-or-later

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.IrisVintage;
import net.irisshaders.iris.compat.dh.DistantHorizonsEventBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MixinMinecraft_Shaders {
    @Shadow
    public WorldClient world;

    @Unique
    private boolean celeritas$shaderWorldChanged;

    @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V", at = @At("HEAD"))
    private void celeritas$trackShaderWorldChange(WorldClient worldClient, String loadingMessage, CallbackInfo ci) {
        this.celeritas$shaderWorldChanged = this.world != worldClient;
    }

    @Inject(
            method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderGlobal;setWorldAndLoadRenderers(Lnet/minecraft/client/multiplayer/WorldClient;)V",
                    shift = At.Shift.BEFORE
            )
    )
    private void celeritas$resetShaderPipelineForWorld(WorldClient worldClient, String loadingMessage, CallbackInfo ci) {
        if (!this.celeritas$shaderWorldChanged) {
            return;
        }

        IrisCommon.getPipelineManager().destroyPipeline();
        if (worldClient != null) {
            IrisCommon.getPipelineManager().preparePipeline(IrisVintage.getDimensionId(worldClient));
        } else {
            DistantHorizonsEventBridge.configureForWorldRender(false);
        }
    }
}
