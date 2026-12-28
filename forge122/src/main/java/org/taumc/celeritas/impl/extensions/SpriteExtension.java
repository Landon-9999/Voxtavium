package org.taumc.celeritas.impl.extensions;

import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

public interface SpriteExtension {
    void celeritas$setEmissiveMask(boolean emissive);
    void celeritas$registerCtmTile(boolean translucent);
    boolean celeritas$hasCtmMetadata();
    void celeritas$setEmissiveOverlay(EmissiveTextures.Overlay overlay);
    EmissiveTextures.Overlay celeritas$getEmissiveOverlay();
    void celeritas$markActive();
    boolean celeritas$shouldUpdate();
}
