/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.mixin.shaders;

import net.minecraftforge.client.model.pipeline.LightUtil;
import net.minecraftforge.client.model.pipeline.VertexLighterSmoothAo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.shader.VintageAmbientOcclusionState;

@Mixin(value = VertexLighterSmoothAo.class, remap = false)
public abstract class MixinVertexLighterSmoothAo {
    @Unique
    private boolean celeritas$separateAoActive;

    @Unique
    private float celeritas$baseRed;

    @Unique
    private float celeritas$baseGreen;

    @Unique
    private float celeritas$baseBlue;

    @Shadow
    protected abstract float getAo(float x, float y, float z);

    @Inject(method = "updateColor", at = @At("HEAD"))
    private void celeritas$captureBaseColor(float[] normal, float[] color, float x, float y, float z,
            float tint, int multiplier, CallbackInfo ci) {
        if (!VintageAmbientOcclusionState.isSeparateAo() || color.length < 4) {
            this.celeritas$separateAoActive = false;
            return;
        }

        this.celeritas$baseRed = color[0];
        this.celeritas$baseGreen = color[1];
        this.celeritas$baseBlue = color[2];

        if (tint != -1.0F) {
            this.celeritas$baseRed *= (multiplier >> 16 & 0xFF) / 255.0F;
            this.celeritas$baseGreen *= (multiplier >> 8 & 0xFF) / 255.0F;
            this.celeritas$baseBlue *= (multiplier & 0xFF) / 255.0F;
        }

        this.celeritas$separateAoActive = true;
    }

    @Inject(method = "updateColor", at = @At("RETURN"))
    private void celeritas$writeSeparateAo(float[] normal, float[] color, float x, float y, float z,
            float tint, int multiplier, CallbackInfo ci) {
        if (!this.celeritas$separateAoActive) {
            return;
        }

        color[0] = this.celeritas$baseRed;
        color[1] = this.celeritas$baseGreen;
        color[2] = this.celeritas$baseBlue;
        float directionalShading = VintageAmbientOcclusionState.isDirectionalShading()
                ? LightUtil.diffuseLight(normal[0], normal[1], normal[2])
                : 1.0F;
        color[3] = this.getAo(x, y, z) * directionalShading;
        this.celeritas$separateAoActive = false;
    }
}
