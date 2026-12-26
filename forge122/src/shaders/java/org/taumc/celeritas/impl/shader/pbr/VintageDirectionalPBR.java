package org.taumc.celeritas.impl.shader.pbr;

import java.util.function.Predicate;
import net.irisshaders.iris.texture.pbr.PBRType;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

public final class VintageDirectionalPBR {
    private VintageDirectionalPBR() {
    }

    public static boolean isDirectional(ResourceLocation location, IResourceManager resources) {
        return PBRType.hasDirectionalSiblings(location.getPath(), EmissiveTextures.suffix(), lookup(location, resources));
    }

    public static boolean useDirectResource(ResourceLocation location, IResourceManager resources) {
        return PBRType.useDirectResource(location.getPath(), EmissiveTextures.suffix(), lookup(location, resources));
    }

    private static Predicate<String> lookup(ResourceLocation location, IResourceManager resources) {
        return path -> EmissiveTextures.hasTexture(resources, new ResourceLocation(location.getNamespace(), path));
    }
}
