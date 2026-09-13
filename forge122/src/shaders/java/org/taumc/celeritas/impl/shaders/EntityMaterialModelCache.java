/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shaders;

import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;

import java.util.Map;
import java.util.WeakHashMap;

public final class EntityMaterialModelCache {
    private static final Map<Model, Boolean> MODELS = new WeakHashMap<>();
    private static boolean lastEnabled;

    private EntityMaterialModelCache() {
    }

    public static boolean enabled() {
        return CeleritasVintage.options().advanced.useShaderEntityTangents
                && CeleritasShadersApi.getInstance().isShaderPackInUse();
    }

    public static void compiled(Model model) {
        MODELS.put(model, enabled());
    }

    public static void refresh() {
        boolean enabled = enabled();
        if (enabled == lastEnabled) return;
        lastEnabled = enabled;
        var iterator = MODELS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (entry.getValue() != enabled) {
                entry.getKey().celeritas$invalidateMaterialDisplayList();
                iterator.remove();
            }
        }
    }

    public interface Model {
        void celeritas$invalidateMaterialDisplayList();
    }
}
