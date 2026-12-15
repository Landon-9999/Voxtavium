package org.embeddedt.embeddium.impl;

import net.irisshaders.iris.compat.dh.DHCompat;
import net.irisshaders.iris.compat.dh.DistantHorizonsTextures;
import org.embeddedt.embeddium.compat.dh.DHCompatService;

public class DHCompatServiceImpl implements DHCompatService {
    @Override
    public boolean hasRenderingEnabled() {
        return DHCompat.hasRenderingEnabled();
    }

    @Override
    public boolean hasTerrainTextures() {
        return DistantHorizonsTextures.enabled();
    }
}
