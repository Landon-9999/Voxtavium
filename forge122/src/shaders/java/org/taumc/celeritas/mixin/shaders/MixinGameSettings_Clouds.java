package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.properties.CloudSetting;
import net.minecraft.client.settings.GameSettings;
import org.taumc.celeritas.impl.render.sky.ShaderCloudRendering;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameSettings.class)
public class MixinGameSettings_Clouds {
    @Shadow
    public int clouds;

    @Inject(method = "shouldRenderClouds", at = @At("HEAD"), cancellable = true)
    private void celeritas$applyShaderPackCloudSetting(CallbackInfoReturnable<Integer> cir) {
        if (this.clouds == 0) {
            return;
        }

        WorldRenderingPipeline pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        if (ShaderCloudRendering.shouldSuppressVanilla(pipeline)) {
            cir.setReturnValue(0);
            return;
        }

        if (pipeline == null) {
            return;
        }

        CloudSetting setting = pipeline.getCloudSetting();
        if (setting == CloudSetting.FAST) {
            cir.setReturnValue(1);
        } else if (setting == CloudSetting.FANCY) {
            cir.setReturnValue(2);
        }
    }
}
