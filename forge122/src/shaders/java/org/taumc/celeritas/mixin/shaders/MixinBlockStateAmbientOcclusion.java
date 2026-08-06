/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.minecraft.block.state.BlockStateContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockStateContainer.StateImplementation.class)
public abstract class MixinBlockStateAmbientOcclusion {
    @ModifyReturnValue(method = "getAmbientOcclusionLightValue", at = @At("RETURN"))
    private float celeritas$applyAmbientOcclusionLevel(float originalValue) {
        float aoLevel = WorldRenderingSettings.INSTANCE.getAmbientOcclusionLevel();
        return 1.0F - aoLevel * (1.0F - originalValue);
    }
}
