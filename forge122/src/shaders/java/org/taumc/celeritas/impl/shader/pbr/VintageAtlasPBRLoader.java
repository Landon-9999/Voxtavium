/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.shader.pbr;

import net.irisshaders.iris.texture.pbr.PBRType;
import net.irisshaders.iris.texture.pbr.loader.PBRTextureLoader;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.embeddedt.embeddium.compat.mc.MCResourceManager;
import org.embeddedt.embeddium.impl.resource.VintageResourceManager;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Map;
import org.taumc.celeritas.impl.render.terrain.EmissiveItemTextures;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class VintageAtlasPBRLoader implements PBRTextureLoader<VintageAtlasTexture> {
    @Override
    public void load(VintageAtlasTexture texture, MCResourceManager resourceManager,
            PBRTextureConsumer pbrTextureConsumer) {
        if (!(resourceManager instanceof VintageResourceManager vintageResourceManager)) {
            return;
        }

        TextureMap atlas = texture.getAtlas();
        VintagePBRAtlasAccess access = (VintagePBRAtlasAccess) atlas;
        IResourceManager resources = vintageResourceManager.getResourceManager();
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        try {
            texture.bind();
            int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
            int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            if (width <= 0 || height <= 0) {
                return;
            }

            int minFilter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER);
            int magFilter = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER);
            int wrapS = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S);
            int wrapT = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T);
            int mipmapLevels = atlas.getMipmapLevels();

            LoadResult normal = this.loadAtlas(resources, access, PBRType.NORMAL, width, height, mipmapLevels,
                    minFilter, magFilter, wrapS, wrapT);
            LoadResult specular = this.loadAtlas(resources, access, PBRType.SPECULAR, width, height, mipmapLevels,
                    minFilter, magFilter, wrapS, wrapT);

            if (normal.atlas != null && normal.atlas.upload()) {
                pbrTextureConsumer.acceptNormalTexture(normal.atlas);
            }
            if (specular.atlas != null && specular.atlas.upload()) {
                pbrTextureConsumer.acceptSpecularTexture(specular.atlas);
            }
            if (normal.count > 0 || specular.count > 0) {
                IRIS_LOGGER.info("Loaded {} normal and {} specular PBR sprites for the {} atlas",
                        normal.count, specular.count, access.celeritas$getBasePath());
            }
        } finally {
            GlStateManager.bindTexture(previousTexture);
        }
    }

    private LoadResult loadAtlas(IResourceManager resources, VintagePBRAtlasAccess access, PBRType type,
            int width, int height, int mipmapLevels, int minFilter, int magFilter, int wrapS, int wrapT) {
        VintagePBRAtlasTexture pbrAtlas = null;
        int count = 0;
        int emissiveCount = 0;
        String emissiveSuffix = type == PBRType.SPECULAR
                && CeleritasVintage.options().advanced.emissiveTextureMode.usesLabPbrTextures() ? EmissiveItemTextures.readSuffix(resources) : null;

        for (Map.Entry<String, TextureAtlasSprite> entry : access.celeritas$getUploadedSprites().entrySet()) {
            ResourceLocation spriteName = new ResourceLocation(entry.getKey());
            ResourceLocation pbrLocation = new ResourceLocation(spriteName.getNamespace(),
                    access.celeritas$getBasePath() + "/" + type.appendSuffix(spriteName.getPath()) + ".png");
            try {
                VintagePBRTextureAtlasSprite sprite;
                try {
                    if (VintageDirectionalPBR.isDirectional(pbrLocation, resources)) {
                        throw new FileNotFoundException(pbrLocation.toString());
                    }
                    sprite = VintagePBRTextureAtlasSprite.load(resources, pbrLocation,
                            entry.getValue(), type, width, height, mipmapLevels);
                } catch (FileNotFoundException missingSpecular) {
                    if (emissiveSuffix == null) {
                        continue;
                    }
                    ResourceLocation emissiveLocation = new ResourceLocation(spriteName.getNamespace(),
                            access.celeritas$getBasePath() + "/" + spriteName.getPath() + emissiveSuffix + ".png");
                    sprite = VintagePBRTextureAtlasSprite.load(resources, emissiveLocation,
                            entry.getValue(), type, width, height, mipmapLevels, true);
                    emissiveCount++;
                }
                if (pbrAtlas == null) {
                    pbrAtlas = new VintagePBRAtlasTexture(type, width, height, mipmapLevels,
                            minFilter, magFilter, wrapS, wrapT);
                }
                pbrAtlas.addSprite(sprite);
                count++;
            } catch (FileNotFoundException ignored) {
            } catch (IOException exception) {
                IRIS_LOGGER.warn("Failed to read PBR sprite {}", pbrLocation, exception);
            } catch (RuntimeException exception) {
                IRIS_LOGGER.warn("Failed to load PBR sprite {}", pbrLocation, exception);
            }
        }

        if (emissiveCount > 0) {
            IRIS_LOGGER.info("Converted {} emissive textures to LabPBR emission masks", emissiveCount);
        }
        return new LoadResult(pbrAtlas, count);
    }

    private static final class LoadResult {
        private final VintagePBRAtlasTexture atlas;
        private final int count;

        private LoadResult(VintagePBRAtlasTexture atlas, int count) {
            this.atlas = atlas;
            this.count = count;
        }
    }
}
