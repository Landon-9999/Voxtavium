package org.taumc.celeritas.impl.render.entity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.tileentity.TileEntityEndPortal;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.embeddedt.embeddium.impl.gl.shader.GlProgram;
import org.embeddedt.embeddium.impl.gl.shader.ShaderConstants;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.render.shader.ShaderLoader;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.model.DisplayListState;

import java.util.Random;

public final class VanillaEndPortalRenderer {
    private static final String PATH = "sodium:blocks/end_portal";
    private static final ResourceLocation SKY = new ResourceLocation("textures/environment/end_sky.png");
    private static final ResourceLocation STARS = new ResourceLocation("textures/entity/end_portal.png");
    private static final int LAYERS = 16;
    private static VanillaEndPortalRenderer instance;
    private static boolean failed;
    private final GlProgram<?> program;
    private final int layers, time, fog, lit, alphaRef;

    private VanillaEndPortalRenderer() {
        var vertex = ShaderLoader.loadShader(ShaderType.VERTEX, PATH + ".vsh", ShaderConstants.EMPTY);
        try {
            var fragment = ShaderLoader.loadShader(ShaderType.FRAGMENT, PATH + ".fsh", ShaderConstants.EMPTY);
            try {
                program = GlProgram.builder(PATH).attachShader(vertex).attachShader(fragment).link(context -> null);
            } finally {
                fragment.delete();
            }
        } finally {
            vertex.delete();
        }
        layers = uniform("u_Layers");
        time = uniform("u_Time");
        fog = uniform("u_FogMode");
        lit = uniform("u_Lit");
        alphaRef = uniform("u_AlphaRef");
        var transform = new float[LAYERS * 4];
        var colors = new float[LAYERS * 3];
        var random = new Random(31100L);
        for (int i = 0; i < LAYERS; i++) {
            float n = i + 1;
            double angle = Math.toRadians((n * n * 4321 + n * 9) * 2);
            float scale = 0.5f * (4.5f - n * 0.25f);
            transform[i * 4] = (float) Math.cos(angle) * scale;
            transform[i * 4 + 1] = (float) Math.sin(angle) * scale;
            transform[i * 4 + 2] = 0.5f + 8.5f / n;
            transform[i * 4 + 3] = 0.5f * (2 + n / 1.5f);
            float weight = i == 0 ? 0.15f : 2f / (18 - i);
            colors[i * 3] = channel(random, 0.1f, weight);
            colors[i * 3 + 1] = channel(random, 0.4f, weight);
            colors[i * 3 + 2] = channel(random, 0.5f, weight);
        }
        program.bind();
        try {
            GL20.glUniform1i(uniform("u_Sky"), 0);
            GL20.glUniform1i(uniform("u_Lightmap"), 1);
            GL20.glUniform1i(uniform("u_Stars"), 2);
            GL20.glUniform4fv(uniform("u_Transform[0]"), transform);
            GL20.glUniform3fv(uniform("u_Color[0]"), colors);
        } finally {
            program.unbind();
        }
    }

    private int uniform(String name) {
        return GL20.glGetUniformLocation(program.handle(), name);
    }

    private static float channel(Random random, float base, float weight) {
        return (int) ((random.nextFloat() * 0.5f + base) * weight * 255) / 255f;
    }

    public static void clear() {
        if (instance != null) instance.program.delete();
        instance = null;
        failed = false;
    }

    public static boolean render(TileEntityEndPortal portal, double x, double y, double z, float offset, int passes) {
        if (failed || passes < 1 || passes > LAYERS || DisplayListState.isCompiling()) return false;
        if (!GL.getCapabilities().OpenGL21 || GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) != 0) return false;
        var alpha = GlStateManager.alphaState;
        if (alpha.alphaTest.currentState && alpha.func != GL11.GL_GREATER && alpha.func != GL11.GL_ALWAYS) return false;
        if (instance == null) {
            try {
                instance = new VanillaEndPortalRenderer();
            } catch (RuntimeException e) {
                failed = true;
                CeleritasVintage.logger().warn("Could not load the End portal shader; using vanilla layers", e);
                return false;
            }
        }
        instance.draw(portal, x, y, z, offset, passes);
        return true;
    }

    private void draw(TileEntityEndPortal portal, double x, double y, double z, float offset, int passes) {
        var textures = Minecraft.getMinecraft().getTextureManager();
        int active = OpenGlHelper.defaultTexUnit + GlStateManager.activeTextureUnit;
        int previousSky = GlStateManager.textureState[0].textureName;
        int previousStars = GlStateManager.textureState[2].textureName;
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT);
        try {
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit + 2);
            textures.bindTexture(STARS);
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            textures.bindTexture(SKY);
            program.bind();
            setupBlend(alphaRef);
            GL20.glUniform1i(layers, passes);
            GL20.glUniform1f(time, Minecraft.getSystemTime() % 800000L / 800000f);
            GL20.glUniform1i(fog, GlStateManager.fogState.fog.currentState ? GlStateManager.fogState.mode : 0);
            GL20.glUniform1i(lit, GlStateManager.textureState[1].texture2DState.currentState ? 1 : 0);
            drawFaces(portal, x, y, z, offset);
        } finally {
            program.unbind();
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit + 2);
            GlStateManager.bindTexture(previousStars);
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            GlStateManager.bindTexture(previousSky);
            GlStateManager.setActiveTexture(active);
            GL11.glPopAttrib();
        }
    }

    static void setupBlend(int alphaRef) {
        var alpha = GlStateManager.alphaState;
        boolean test = alpha.alphaTest.currentState && alpha.func == GL11.GL_GREATER;
        GL20.glUniform1f(alphaRef, test ? Math.max(0f, Math.min(1f, alpha.ref)) : -1f);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    private static void drawFaces(TileEntityEndPortal portal, double x, double y, double z, float offset) {
        var tessellator = Tessellator.getInstance();
        var buffer = tessellator.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION);
        double x1 = x + 1, y1 = y + 1, z1 = z + 1;
        if (portal.shouldRenderFace(EnumFacing.UP)) {
            double surface = y + offset;
            buffer.pos(x, surface, z1).endVertex();
            buffer.pos(x1, surface, z1).endVertex();
            buffer.pos(x1, surface, z).endVertex();
            buffer.pos(x, surface, z).endVertex();
        }
        if (portal.shouldRenderFace(EnumFacing.DOWN)) {
            buffer.pos(x, y, z).endVertex();
            buffer.pos(x1, y, z).endVertex();
            buffer.pos(x1, y, z1).endVertex();
            buffer.pos(x, y, z1).endVertex();
        }
        if (portal.shouldRenderFace(EnumFacing.SOUTH)) {
            buffer.pos(x, y, z1).endVertex();
            buffer.pos(x1, y, z1).endVertex();
            buffer.pos(x1, y1, z1).endVertex();
            buffer.pos(x, y1, z1).endVertex();
        }
        if (portal.shouldRenderFace(EnumFacing.NORTH)) {
            buffer.pos(x, y1, z).endVertex();
            buffer.pos(x1, y1, z).endVertex();
            buffer.pos(x1, y, z).endVertex();
            buffer.pos(x, y, z).endVertex();
        }
        if (portal.shouldRenderFace(EnumFacing.WEST)) {
            buffer.pos(x, y, z).endVertex();
            buffer.pos(x, y, z1).endVertex();
            buffer.pos(x, y1, z1).endVertex();
            buffer.pos(x, y1, z).endVertex();
        }
        if (portal.shouldRenderFace(EnumFacing.EAST)) {
            buffer.pos(x1, y1, z).endVertex();
            buffer.pos(x1, y1, z1).endVertex();
            buffer.pos(x1, y, z1).endVertex();
            buffer.pos(x1, y, z).endVertex();
        }
        tessellator.draw();
    }
}
