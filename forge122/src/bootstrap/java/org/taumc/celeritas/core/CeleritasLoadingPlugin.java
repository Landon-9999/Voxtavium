// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.core;

import net.minecraft.launchwrapper.Launch;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import org.jetbrains.annotations.Nullable;
import zone.rong.mixinbooter.IEarlyMixinLoader;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@IFMLLoadingPlugin.Name("Celeritas")
@IFMLLoadingPlugin.MCVersion("1.12.2")
public class CeleritasLoadingPlugin implements IFMLLoadingPlugin, IEarlyMixinLoader {
    private static final String READY_KEY = "celeritas:lwjgl3ify-ready";

    public CeleritasLoadingPlugin() {
        if (isModernJava() && !isLwjgl3ifyReady()) {
            throw new IllegalStateException("Celeritas requires Java 21 and a working lwjgl3ify/RFB bootstrap");
        }
    }

    private static boolean isModernJava() {
        String version = System.getProperty("java.specification.version", "8");
        try {
            return Integer.parseInt(version) >= 21;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static boolean isLwjgl3ifyReady() {
        return Launch.blackboard != null && Boolean.TRUE.equals(Launch.blackboard.get(READY_KEY));
    }

    @Override
    public @Nullable String[] getASMTransformerClass() {
        return new String[0];
    }

    @Override
    public @Nullable String getModContainerClass() {
        return null;
    }

    @Override
    public @Nullable String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> map) {
    }

    @Override
    public @Nullable String getAccessTransformerClass() {
        return null;
    }

    @Override
    public List<String> getMixinConfigs() {
        return isLwjgl3ifyReady()
                ? Collections.singletonList("mixins.celeritas.json")
                : Collections.emptyList();
    }
}
