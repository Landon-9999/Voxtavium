package org.embeddedt.embeddium.impl.resource;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.embeddedt.embeddium.compat.mc.MCAbstractTexture;
import org.embeddedt.embeddium.compat.mc.MCResourceLocation;
import org.embeddedt.embeddium.compat.mc.MCTextureManager;
import org.lwjgl.opengl.GL11;

public class VintageTextureManager implements MCTextureManager {
    private final TextureManager textureManager;

    public VintageTextureManager(TextureManager textureManager) {
        this.textureManager = textureManager;
    }

    @Override
    public MCAbstractTexture getTexture(MCResourceLocation path) {
        var location = VintageResourceLocation.unwrap(path);
        ITextureObject texture = this.textureManager.getTexture(location);
        if (texture == null) {
            int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            try {
                texture = new SimpleTexture(location);
                if (!this.textureManager.loadTexture(location, texture)) return null;
            } finally {
                GlStateManager.bindTexture(previous);
            }
        }
        return texture == TextureUtil.MISSING_TEXTURE ? null : new VintageAbstractTexture(texture);
    }
}
