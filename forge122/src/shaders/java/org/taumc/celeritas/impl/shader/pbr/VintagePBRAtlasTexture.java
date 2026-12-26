/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.shader.pbr;

import net.irisshaders.iris.texture.pbr.PBRType;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import org.embeddedt.embeddium.compat.mc.MCAbstractTexture;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.io.IOException;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

public final class VintagePBRAtlasTexture extends AbstractTexture implements MCAbstractTexture {
    private static final int MAX_FILL_PIXELS = 1 << 20;

    private final PBRType type;
    private final int width;
    private final int height;
    private final int mipmapLevels;
    private final int minFilter;
    private final int magFilter;
    private final int wrapS;
    private final int wrapT;
    private final List<VintagePBRTextureAtlasSprite> animatedSprites = new ArrayList<>();

    public VintagePBRAtlasTexture(PBRType type, int width, int height, int mipmapLevels,
            int minFilter, int magFilter, int wrapS, int wrapT) {
        this.type = type;
        this.width = width;
        this.height = height;
        this.mipmapLevels = mipmapLevels;
        this.minFilter = minFilter;
        this.magFilter = magFilter;
        this.wrapS = wrapS;
        this.wrapT = wrapT;
    }

    boolean upload(List<VintagePBRTextureAtlasSprite> sprites) {
        boolean uploaded = false;
        try {
            TextureUtil.allocateTextureImpl(this.getGlTextureId(), this.mipmapLevels, this.width, this.height);
            this.bind();
            this.fillDefaultColor();
            for (VintagePBRTextureAtlasSprite sprite : sprites) {
                sprite.uploadCurrentFrame();
                if (sprite.hasAnimationMetadata()) {
                    this.animatedSprites.add(sprite);
                } else {
                    sprite.clearFramesTextureData();
                }
            }
            this.applyTextureParameters();
            uploaded = true;
            return true;
        } catch (RuntimeException exception) {
            return false;
        } finally {
            if (!uploaded) {
                this.close();
                this.deleteGlTexture();
            }
        }
    }

    public void updateAnimations() {
        boolean bound = false;
        for (VintagePBRTextureAtlasSprite sprite : this.animatedSprites) {
            if (!sprite.shouldAdvanceAnimation()) {
                continue;
            }
            if (!bound) {
                this.bind();
                bound = true;
            }
            sprite.advanceAnimation();
        }
        if (bound) {
            this.applyTextureParameters();
        }
    }

    @Override
    public int getId() {
        return this.getGlTextureId();
    }

    @Override
    public void releaseId() {
        this.deleteGlTexture();
    }

    @Override
    public void bind() {
        GlStateManager.bindTexture(this.getGlTextureId());
    }

    @Override
    public void close() {
        this.animatedSprites.clear();
    }

    @Override
    public void loadTexture(IResourceManager resourceManager) throws IOException {
    }

    private void fillDefaultColor() {
        int maxWidth = Math.max(1, this.width);
        int rows = Math.max(1, Math.min(this.height, MAX_FILL_PIXELS / maxWidth));
        IntBuffer fill = BufferUtils.createIntBuffer(maxWidth * rows);
        int color = rgbaToArgb(this.type.getDefaultValue());
        while (fill.hasRemaining()) {
            fill.put(color);
        }

        for (int level = 0; level <= this.mipmapLevels; level++) {
            int levelWidth = Math.max(1, this.width >> level);
            int levelHeight = Math.max(1, this.height >> level);
            int rowsPerUpload = Math.max(1, fill.capacity() / levelWidth);
            for (int y = 0; y < levelHeight; y += rowsPerUpload) {
                int uploadRows = Math.min(rowsPerUpload, levelHeight - y);
                fill.position(0);
                fill.limit(levelWidth * uploadRows);
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, level, 0, y, levelWidth, uploadRows,
                        GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, fill);
            }
        }
    }

    private void applyTextureParameters() {
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, this.minFilter);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, this.magFilter);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, this.wrapS);
        GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, this.wrapT);
    }

    private static int rgbaToArgb(int color) {
        return color >>> 8 | color << 24;
    }
}
