/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.shader.pbr;

import net.irisshaders.iris.texture.pbr.PBRType;
import net.irisshaders.iris.texture.pbr.loader.PBRTextureLoader;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.embeddedt.embeddium.compat.mc.MCAbstractTexture;
import org.embeddedt.embeddium.compat.mc.MCResourceManager;
import org.embeddedt.embeddium.impl.resource.VintageResourceManager;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;
import org.taumc.celeritas.impl.shaders.EmissiveTextureMask;

import java.io.FileNotFoundException;
import java.io.IOException;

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
        boolean authored = EmissiveTextures.hasTexture(resources, location);
        String suffix = type == PBRType.SPECULAR && CeleritasVintage.options().advanced.emissiveTextureMode.usesLabPbrTextures()
                ? EmissiveTextures.suffix() : null;
        if (!authored && suffix == null) return null;
        boolean directional = VintageDirectionalPBR.isDirectional(location, resources);
        ResourceLocation overlay = null;
        if (!authored || directional) {
            if (!type.canUseEmission(suffix, directional)) return null;
            overlay = EmissiveTextures.standaloneLocation(base);
            if (overlay == null || !EmissiveTextures.hasTexture(resources, overlay)) return null;
        }
        MaterialTexture texture = new MaterialTexture(location);
        try {
            if (overlay == null) texture.loadTexture(resources);
            else texture.loadEmission(resources, overlay);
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

        private void loadEmission(IResourceManager resources, ResourceLocation location) throws IOException {
            try (var resource = resources.getResource(location)) {
                var image = TextureUtil.readBufferedImage(resource.getInputStream());
                if (image == null) throw new IOException("Invalid emissive texture: " + location);
                int width = image.getWidth();
                int height = image.getHeight();
                int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
                EmissiveTextureMask.convertToLabPbr(pixels);
                TextureUtil.allocateTexture(getGlTextureId(), width, height);
                TextureUtil.uploadTexture(getGlTextureId(), pixels, width, height);
            }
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
