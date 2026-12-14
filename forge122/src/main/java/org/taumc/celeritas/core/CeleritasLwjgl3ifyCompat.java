// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.core;

import com.gtnewhorizons.retrofuturabootstrap.api.PluginContext;

public final class CeleritasLwjgl3ifyCompat {
    private CeleritasLwjgl3ifyCompat() {
    }

    public static void apply(PluginContext context) {
        var handle = context.loadedPluginsById().get("thalliumrelauncher").findTransformerById("redirect");
        if (handle == null) {
            throw new IllegalStateException("Thallium Relauncher's redirect transformer is not registered");
        }
        handle.exclusions().add("org.embeddedt.embeddium");
        handle.exclusions().add("org.taumc.celeritas");
        handle.exclusions().add("net.irisshaders.iris");
    }
}
