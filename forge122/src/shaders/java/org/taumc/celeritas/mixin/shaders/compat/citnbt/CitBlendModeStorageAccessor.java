package org.taumc.celeritas.mixin.shaders.compat.citnbt;

import net.irisshaders.iris.gl.blending.BlendMode;
import net.irisshaders.iris.gl.blending.BlendModeStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = BlendModeStorage.class, remap = false)
public interface CitBlendModeStorageAccessor {
    @Accessor(value = "originalBlendEnable", remap = false)
    static boolean getOriginalBlendEnable() {
        throw new AssertionError();
    }

    @Accessor(value = "originalBlend", remap = false)
    static BlendMode getOriginalBlend() {
        throw new AssertionError();
    }

    @Accessor(value = "originalBlendEnable", remap = false)
    static void setOriginalBlendEnable(boolean enabled) {
        throw new AssertionError();
    }

    @Accessor(value = "originalBlend", remap = false)
    static void setOriginalBlend(BlendMode blend) {
        throw new AssertionError();
    }
}
