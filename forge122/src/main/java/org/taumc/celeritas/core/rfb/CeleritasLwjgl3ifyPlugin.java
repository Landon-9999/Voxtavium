// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.core.rfb;

import com.gtnewhorizons.retrofuturabootstrap.api.PluginContext;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbClassTransformer;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbPlugin;
import net.minecraft.launchwrapper.Launch;
import org.taumc.celeritas.core.CeleritasLwjgl3ifyCompat;

public final class CeleritasLwjgl3ifyPlugin implements RfbPlugin {
    private PluginContext context;

    @Override
    public void onConstruction(PluginContext ctx) {
        if (!ctx.loadedPluginsById().containsKey("thalliumrelauncher")
                || !Boolean.TRUE.equals(Launch.blackboard.get("thalliumrelauncher:rfb-booted"))) {
            throw new IllegalStateException("Voxtavium requires Thallium Relauncher");
        }
        this.context = ctx;
        Launch.blackboard.put("celeritas:thallium-ready", Boolean.TRUE);
    }

    @Override
    public RfbClassTransformer[] makeTransformers() {
        CeleritasLwjgl3ifyCompat.apply(this.context);
        return new RfbClassTransformer[0];
    }
}
