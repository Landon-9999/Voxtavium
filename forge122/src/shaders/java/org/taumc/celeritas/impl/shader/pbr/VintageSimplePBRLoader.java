/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shader.pbr;

import net.irisshaders.iris.texture.pbr.PBRType;
import net.irisshaders.iris.texture.pbr.loader.PBRTextureLoader;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.embeddedt.embeddium.compat.mc.MCAbstractTexture;
import org.embeddedt.embeddium.compat.mc.MCResourceManager;
import org.embeddedt.embeddium.impl.resource.VintageResourceManager;
import org.taumc.celeritas.CeleritasVintage;

import java.io.FileNotFoundException;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class VintageSimplePBRLoader implements PBRTextureLoader<VintageSimpleTexture> {
    @Override
    public void load(VintageSimpleTexture texture, MCResourceManager resourceManager, PBRTextureConsumer consumer) {
        if (!CeleritasVintage.options().advanced.useShaderEntityPbrTextures) return;
        IResourceManager resources = ((VintageResourceManager) resourceManager).getResourceManager();
        MaterialTexture normal = load(texture.getLocation(), resources, PBRType.NORMAL);
        if (normal != null) consumer.acceptNormalTexture(normal);
        MaterialTexture specular = load(texture.getLocation(), resources, PBRType.SPECULAR);
        if (specular != null) consumer.acceptSpecularTexture(specular);
        if (normal != null || specular != null) {
            IRIS_LOGGER.debug("Loaded standalone PBR maps for " + texture.getLocation()
                    + ": normal=" + (normal != null) + ", specular=" + (specular != null));
        }
    }

    private static MaterialTexture load(ResourceLocation base, IResourceManager resources, PBRType type) {
        ResourceLocation location = new ResourceLocation(base.getNamespace(), type.appendSuffix(base.getPath()));
        if (VintageDirectionalPBR.isDirectional(location, resources)) return null;
        MaterialTexture texture = new MaterialTexture(location);
        try {
            texture.loadTexture(resources);
            return texture;
        } catch (FileNotFoundException e) {
            texture.close();
            return null;
        } catch (Exception e) {
            texture.close();
            IRIS_LOGGER.warn("Failed to load standalone {} map for {}", type, base, e);
            return null;
        }
    }

    private static final class MaterialTexture extends SimpleTexture implements MCAbstractTexture {
        private MaterialTexture(ResourceLocation location) {
            super(location);
        }

        @Override
        public int getId() {
            return this.getGlTextureId();
        }

        @Override
        public void bind() {
            GlStateManager.bindTexture(this.getId());
        }

        @Override
        public void releaseId() {
            this.deleteGlTexture();
        }

        @Override
        public void close() {
            this.deleteGlTexture();
        }
    }
}
