package org.taumc.celeritas.impl.render.skin;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.gl.blending.BlendModeStorage;
import net.irisshaders.iris.gl.texture.TextureUploadHelper;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;

final class SkinGlint {
    private static final int SIZE = 64;
    private static final IntBuffer PIXELS = BufferUtils.createIntBuffer(SIZE * SIZE);
    private static final FloatBuffer BLACK_FOG = BufferUtils.createFloatBuffer(4).put(3, 1.0F);
    private static final int[] WAVE = new int[128];

    static {
        for (int i = 0; i < WAVE.length; i++) {
            double wave = 0.5 + 0.5 * Math.cos(i * 2.0 * Math.PI / WAVE.length);
            WAVE[i] = (int) (96 * wave * wave * wave * wave);
        }
    }

    private int texture;
    private int[] lastMask;
    private int lastTick;

    void render(int[] mask, Runnable draw) {
        int active = OpenGlHelper.defaultTexUnit + GlStateManager.activeTextureUnit;
        int base = GlStateManager.textureState[0].textureName;
        boolean textured = GlStateManager.textureState[0].texture2DState.currentState;
        var current = IrisCommon.getPipelineManager().getPipelineNullable();
        var pipeline = current instanceof VintageIrisRenderingPipeline vintage ? vintage : null;
        int alphaState = pipeline == null ? -1 : pipeline.beginVintageItemGlintRendering();
        try {
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            if (!textured) GlStateManager.enableTexture2D();
            bind(mask);
            drawOverlay(draw, pipeline != null && alphaState < 0);
        } finally {
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GlStateManager.bindTexture(base);
            if (!textured) GlStateManager.disableTexture2D();
            try {
                if (pipeline != null) pipeline.endVintageItemGlintRendering(alphaState);
            } finally {
                GlStateManager.setActiveTexture(active);
            }
        }
    }

    private static void drawOverlay(Runnable draw, boolean parentShader) {
        boolean lighting = GlStateManager.lightingState.currentState;
        boolean depthMask = GlStateManager.depthState.maskEnabled;
        int depthFunc = GlStateManager.depthState.depthFunc;
        float lightX = OpenGlHelper.lastBrightnessX;
        float lightY = OpenGlHelper.lastBrightnessY;
        GL11.glPushAttrib(GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_FOG_BIT);
        try {
            if (parentShader) GL11.glDrawBuffer(GL11.glGetInteger(GL20.GL_DRAW_BUFFER0));
            if (parentShader || !BlendModeStorage.isBlendLocked()) {
                GL11.glEnable(GL11.GL_BLEND);
                GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
            }
            GlStateManager.depthMask(false);
            GlStateManager.depthFunc(GL11.GL_EQUAL);
            GlStateManager.disableLighting();
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            GlStateManager.glFog(GL11.GL_FOG_COLOR, BLACK_FOG);
            GlStateManager.resetColor();
            GlStateManager.color(1, 1, 1, 1);
            draw.run();
        } finally {
            GL11.glPopAttrib();
            GlStateManager.resetColor();
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightX, lightY);
            if (lighting) GlStateManager.enableLighting();
            GlStateManager.depthFunc(depthFunc);
            GlStateManager.depthMask(depthMask);
        }
    }

    private void bind(int[] mask) {
        int tick = (int) (System.nanoTime() / 50_000_000L);
        boolean allocate = texture == 0;
        if (allocate) texture = TextureUtil.glGenTextures();
        GlStateManager.bindTexture(texture);
        if (mask == lastMask && tick == lastTick) return;

        for (int i = 0; i < mask.length; i++) {
            int alpha = mask[i] >>> 24;
            int pixel = 0;
            if (alpha != 0) {
                int x = i % SIZE;
                int y = i / SIZE;
                int first = WAVE[(5 * x + 9 * y - 3 * tick) & 127];
                int second = WAVE[(7 * x - 4 * y + 2 * tick) & 127];
                int blue = (24 + first + second) * alpha / 255;
                pixel = 0xff000000 | (blue * 3 / 5 << 16) | (blue / 3 << 8) | blue;
            }
            PIXELS.put(i, pixel);
        }
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            TextureUploadHelper.resetTextureUploadState();
            GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, GL11.GL_FALSE);
            if (allocate) {
                GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
                GlStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, SIZE, SIZE, 0,
                        GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, PIXELS);
            } else {
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, SIZE, SIZE,
                        GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, PIXELS);
            }
        } finally {
            GL11.glPopClientAttrib();
        }
        lastMask = mask;
        lastTick = tick;
    }

    void release() {
        if (texture != 0) TextureUtil.deleteTexture(texture);
        texture = 0;
        lastMask = null;
    }
}
