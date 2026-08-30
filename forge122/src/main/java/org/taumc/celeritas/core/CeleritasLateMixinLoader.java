package org.taumc.celeritas.core;

import zone.rong.mixinbooter.Context;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.Collections;
import java.util.List;

public final class CeleritasLateMixinLoader implements ILateMixinLoader {
    @Override
    public List<String> getMixinConfigs() {
        return Collections.singletonList("mixins.celeritas.biomesoplenty.json");
    }

    @Override
    public boolean shouldMixinConfigQueue(Context context) {
        return context.isModPresent("biomesoplenty");
    }
}
