package org.taumc.celeritas.impl.render.sky;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

public final class SmoothSkyRenderer {
    private static final double RADIUS = 16.0D;

    private SmoothSkyRenderer() {
    }

    public static void renderShaderSky(float red, float green, float blue) {
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();

        GlStateManager.depthMask(false);
        GlStateManager.disableFog();
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.color(red, green, blue, 1.0F);

        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);

        addFace(buffer, -RADIUS, -RADIUS, -RADIUS, -RADIUS, RADIUS, -RADIUS, RADIUS, RADIUS, -RADIUS,
                RADIUS, -RADIUS, -RADIUS, red, green, blue);
        addFace(buffer, RADIUS, -RADIUS, RADIUS, RADIUS, RADIUS, RADIUS, -RADIUS, RADIUS, RADIUS,
                -RADIUS, -RADIUS, RADIUS, red, green, blue);
        addFace(buffer, -RADIUS, -RADIUS, RADIUS, -RADIUS, RADIUS, RADIUS, -RADIUS, RADIUS, -RADIUS,
                -RADIUS, -RADIUS, -RADIUS, red, green, blue);
        addFace(buffer, RADIUS, -RADIUS, -RADIUS, RADIUS, RADIUS, -RADIUS, RADIUS, RADIUS, RADIUS,
                RADIUS, -RADIUS, RADIUS, red, green, blue);
        addFace(buffer, -RADIUS, RADIUS, -RADIUS, -RADIUS, RADIUS, RADIUS, RADIUS, RADIUS, RADIUS,
                RADIUS, RADIUS, -RADIUS, red, green, blue);
        addFace(buffer, -RADIUS, -RADIUS, RADIUS, -RADIUS, -RADIUS, -RADIUS, RADIUS, -RADIUS, -RADIUS,
                RADIUS, -RADIUS, RADIUS, red, green, blue);

        tessellator.draw();
        GlStateManager.enableCull();
    }

    private static void addFace(BufferBuilder buffer, double x0, double y0, double z0, double x1, double y1,
            double z1, double x2, double y2, double z2, double x3, double y3, double z3, float red, float green,
            float blue) {
        addVertex(buffer, x0, y0, z0, red, green, blue);
        addVertex(buffer, x1, y1, z1, red, green, blue);
        addVertex(buffer, x2, y2, z2, red, green, blue);
        addVertex(buffer, x3, y3, z3, red, green, blue);
    }

    private static void addVertex(BufferBuilder buffer, double x, double y, double z, float red, float green,
            float blue) {
        buffer.pos(x, y, z).color(red, green, blue, 1.0F).endVertex();
    }
}
