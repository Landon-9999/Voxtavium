/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shader.pbr;

import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.util.ResourceLocation;
import org.embeddedt.embeddium.impl.resource.VintageAbstractTexture;

import java.util.function.ToIntFunction;

public final class VintageSimpleTexture extends VintageAbstractTexture {
    private final ResourceLocation location;
    private int emissiveGeneration = -1;
    private int emissiveTexture;

    public VintageSimpleTexture(SimpleTexture texture, ResourceLocation location) {
        super(texture);
        this.location = location;
    }

    public ResourceLocation getLocation() {
        return this.location;
    }

    public int getEmissiveTexture(int generation, ToIntFunction<ResourceLocation> resolve) {
        if (emissiveGeneration != generation) {
            emissiveTexture = resolve.applyAsInt(location);
            emissiveGeneration = generation;
        }
        return emissiveTexture;
    }
}
