/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.shader.pbr;

import net.minecraft.client.renderer.texture.TextureMap;
import org.embeddedt.embeddium.impl.resource.VintageAbstractTexture;

public final class VintageAtlasTexture extends VintageAbstractTexture {
    public VintageAtlasTexture(TextureMap texture) {
        super(texture);
    }

    public TextureMap getAtlas() {
        return (TextureMap) this.getTexture();
    }
}
