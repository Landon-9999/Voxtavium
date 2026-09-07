// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.mixin.compat.inspirations;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Map;
import java.util.function.Function;

@Pseudo
@Mixin(targets = "knightminer.inspirations.shared.client.TextureModel", remap = false)
public abstract class InspirationsTextureModelMixin {
    @Redirect(
            method = "getCachedTextureModel",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"
            ),
            remap = false,
            require = 0
    )
    @SuppressWarnings({"rawtypes", "unchecked"})
    private Object celeritas$synchronizeTextureModelCache(Map cache, Object key, Function mappingFunction) {
        synchronized (cache) {
            return cache.computeIfAbsent(key, mappingFunction);
        }
    }
}
