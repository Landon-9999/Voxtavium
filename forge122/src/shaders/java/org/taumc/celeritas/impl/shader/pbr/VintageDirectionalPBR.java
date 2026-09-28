package org.taumc.celeritas.impl.shader.pbr;

import java.io.IOException;
import net.irisshaders.iris.texture.pbr.PBRType;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;

public final class VintageDirectionalPBR {
    private VintageDirectionalPBR() {
    }

    public static boolean isDirectional(ResourceLocation location, IResourceManager resources) {
        return PBRType.hasDirectionalSiblings(location.getPath(), path -> {
            try (IResource resource = resources.getResource(new ResourceLocation(location.getNamespace(), path))) {
                return true;
            } catch (IOException e) {
                return false;
            }
        });
    }
}
