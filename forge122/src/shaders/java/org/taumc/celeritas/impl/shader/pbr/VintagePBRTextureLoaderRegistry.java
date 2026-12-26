/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.shader.pbr;

import net.irisshaders.iris.texture.pbr.loader.PBRTextureLoader;
import net.irisshaders.iris.texture.pbr.loader.PBRTextureLoaderRegistry;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.impl.render.skin.PlayerSkinTexture;

import java.util.HashMap;
import java.util.Map;

public final class VintagePBRTextureLoaderRegistry implements PBRTextureLoaderRegistry {
    private final Map<Class<?>, PBRTextureLoader<?>> loaders = new HashMap<>();

    public VintagePBRTextureLoaderRegistry() {
        this.register(VintageAtlasTexture.class, new VintageAtlasPBRLoader());
        this.register(VintageSimpleTexture.class, new VintageSimplePBRLoader());
        this.register(PlayerSkinTexture.class, PlayerSkinTexture::loadMaterial);
    }

    @Override
    public <T> void register(Class<? extends T> clazz, PBRTextureLoader<T> loader) {
        this.loaders.put(clazz, loader);
    }

    @Override
    @SuppressWarnings("unchecked")
    public @Nullable <T> PBRTextureLoader<T> getLoader(Class<? extends T> clazz) {
        return (PBRTextureLoader<T>) this.loaders.get(clazz);
    }
}
