package org.taumc.celeritas.impl.extensions;

public interface SpriteExtension {
    void celeritas$setEmissiveSprite(net.minecraft.client.renderer.texture.TextureAtlasSprite sprite);
    void celeritas$markActive();
    boolean celeritas$shouldUpdate();
}
