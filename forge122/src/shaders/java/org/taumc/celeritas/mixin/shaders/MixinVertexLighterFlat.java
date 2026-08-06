/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.mixin.shaders;

import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.minecraftforge.client.model.pipeline.LightUtil;
import net.minecraftforge.client.model.pipeline.VertexLighterFlat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.shader.VintageAmbientOcclusionState;

@Mixin(value = VertexLighterFlat.class, remap = false)
public abstract class MixinVertexLighterFlat {
    @Shadow
    private boolean diffuse;

    @Inject(method = "processQuad", at = @At("HEAD"))
    private void celeritas$beginSeparateAo(CallbackInfo ci) {
        boolean separateAo = WorldRenderingSettings.INSTANCE.shouldUseSeparateAo();
        VintageAmbientOcclusionState.begin(separateAo, this.diffuse);
        if (separateAo) {
            this.diffuse = false;
        }
    }

    @Inject(method = "processQuad", at = @At("RETURN"))
    private void celeritas$endSeparateAo(CallbackInfo ci) {
        if (VintageAmbientOcclusionState.isSeparateAo()) {
            this.diffuse = VintageAmbientOcclusionState.wasDiffuse();
        }
        VintageAmbientOcclusionState.end();
    }

    @Inject(method = "updateColor", at = @At("RETURN"))
    private void celeritas$writeFlatBrightness(float[] normal, float[] color, float x, float y, float z,
            float tint, int multiplier, CallbackInfo ci) {
        if (VintageAmbientOcclusionState.isSeparateAo() && color.length >= 4) {
            color[3] = VintageAmbientOcclusionState.isDirectionalShading()
                    ? LightUtil.diffuseLight(normal[0], normal[1], normal[2])
                    : 1.0F;
        }
    }
}
