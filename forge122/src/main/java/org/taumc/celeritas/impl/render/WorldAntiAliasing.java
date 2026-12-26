package org.taumc.celeritas.impl.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.client.shader.ShaderGroup;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.core.rfb.state.BatchGlState;
import org.taumc.celeritas.impl.gui.SodiumGameOptions.AntiAliasingMode;

import java.io.IOException;

public final class WorldAntiAliasing extends ShaderGroup {
    private static WorldAntiAliasing current;
    private static Framebuffer source;

    private final Framebuffer output;
    private final int linearSampler;

    private WorldAntiAliasing(Minecraft client, Framebuffer main) throws IOException {
        super(client.getTextureManager(), client.getResourceManager(), main, new ResourceLocation("celeritas", "shaders/post/fxaa.json"));
        output = getFramebufferRaw("output");
        if (output == null) {
            deleteShaderGroup();
            throw new IOException("Missing anti-aliasing output framebuffer");
        }
        linearSampler = GL33.glGenSamplers();
        GL33.glSamplerParameteri(linearSampler, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL33.glSamplerParameteri(linearSampler, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL33.glSamplerParameteri(linearSampler, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL33.glSamplerParameteri(linearSampler, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        resize(main);
    }

    @Override
    public void parseGroup(TextureManager textures, ResourceLocation location) throws IOException {
        try {
            super.parseGroup(textures, location);
        } catch (IOException e) {
            deleteShaderGroup();
            throw e;
        }
    }

    private void resize(Framebuffer main) {
        createBindFramebuffers(main.framebufferWidth, main.framebufferHeight);
    }

    public static void release() {
        if (current != null) {
            current.deleteShaderGroup();
            GL33.glDeleteSamplers(current.linearSampler);
            current = null;
        }
        source = null;
    }

    public static void apply(Minecraft client, float partialTicks) {
        if (CeleritasVintage.options().quality.antiAliasing != AntiAliasingMode.FXAA
                || !OpenGlHelper.isFramebufferEnabled() || CeleritasShadersApi.getInstance().isShaderPackInUse()) {
            if (source != null) release();
            return;
        }
        Framebuffer main = client.getFramebuffer();
        if (current == null && source == main) return;

        int active = GlStateManager.activeTextureUnit;
        int previousTexture = GlStateManager.textureState[0].textureName;
        boolean textureEnabled = GlStateManager.textureState[0].texture2DState.currentState;
        boolean alpha = GlStateManager.alphaState.alphaTest.currentState;
        boolean cull = GlStateManager.cullState.cullFace.currentState;
        boolean colorMaterial = GlStateManager.colorMaterialState.colorMaterial.currentState;
        boolean lighting = GlStateManager.lightingState.currentState;
        boolean depth = GlStateManager.depthState.depthTest.currentState;
        boolean depthMask = GlStateManager.depthState.maskEnabled;
        boolean fog = GlStateManager.fogState.fog.currentState;
        var blend = GlStateManager.blendState;
        boolean blending = blend.blend.currentState;
        int src = blend.srcFactor, dst = blend.dstFactor, srcAlpha = blend.srcFactorAlpha, dstAlpha = blend.dstFactorAlpha;
        BatchGlState state = BatchGlState.current();
        int sampler = state == null ? GL30.glGetIntegeri(GL33.GL_SAMPLER_BINDING, 0) : state.samplerZeroBinding();
        try {
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            if (source != main) {
                release();
                source = main;
                try {
                    current = new WorldAntiAliasing(client, main);
                } catch (IOException e) {
                    CeleritasVintage.logger().error("Could not load FXAA", e);
                    return;
                }
            } else if (current.output.framebufferWidth != main.framebufferWidth || current.output.framebufferHeight != main.framebufferHeight) {
                current.resize(main);
            }
            GL33.glBindSampler(0, current.linearSampler);
            current.render(partialTicks);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, current.output.framebufferObject);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, main.framebufferObject);
            int w = main.framebufferWidth, h = main.framebufferHeight;
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        } finally {
            GL33.glBindSampler(0, sampler);
            if (state != null) state.samplerZeroRestored(sampler);
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GlStateManager.bindTexture(previousTexture);
            if (textureEnabled) GlStateManager.enableTexture2D(); else GlStateManager.disableTexture2D();
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit + active);
            if (alpha) GlStateManager.enableAlpha(); else GlStateManager.disableAlpha();
            if (cull) GlStateManager.enableCull(); else GlStateManager.disableCull();
            if (colorMaterial) GlStateManager.enableColorMaterial(); else GlStateManager.disableColorMaterial();
            if (lighting) GlStateManager.enableLighting(); else GlStateManager.disableLighting();
            if (depth) GlStateManager.enableDepth(); else GlStateManager.disableDepth();
            GlStateManager.depthMask(depthMask);
            if (fog) GlStateManager.enableFog(); else GlStateManager.disableFog();
            GlStateManager.tryBlendFuncSeparate(src, dst, srcAlpha, dstAlpha);
            if (blending) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
        }
    }
}
