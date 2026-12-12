package org.taumc.celeritas.impl.render.sky;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.opengl.GL11;

public final class SmoothSkyRenderer {
    private static final double RADIUS = 16.0D;
    private static final int TWILIGHT_HALF_COLUMNS = 12;
    private static final int TWILIGHT_HALF_ROWS = 6;
    private static final int HORIZON_SEGMENTS = 32;
    private static final int HORIZON_ROWS = 6;
    private static final double HORIZON_HEIGHT = RADIUS * Math.tan(Math.toRadians(25.0D));
    private static SkyMesh twilight;
    private static SkyMesh horizon;

    private SmoothSkyRenderer() {
    }

    public static void renderTwilight(float[] colors, float celestialAngle, int pass, boolean fogCoversLowerSky) {
        float red = colors[0], green = colors[1], blue = colors[2];
        if (pass != 2) {
            float eyeRed = (red * 30 + green * 59 + blue * 11) / 100;
            green = (red * 30 + green * 70) / 100;
            blue = (red * 30 + blue * 70) / 100;
            red = eyeRed;
        }

        if (twilight == null) twilight = buildTwilight();
        twilight.tint(red, green, blue, colors[3]);
        boolean reverse = MathHelper.sin(celestialAngle * (float) (2 * Math.PI)) >= 0;
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        if (reverse) {
            GlStateManager.pushMatrix();
            GlStateManager.scale(-1.0F, 1.0F, -1.0F);
        }
        try {
            twilight.draw(OpenGlHelper.useVbo(), fogCoversLowerSky);
        } finally {
            if (reverse) GlStateManager.popMatrix();
            GlStateManager.resetColor();
            GlStateManager.shadeModel(GL11.GL_FLAT);
        }
    }

    private static SkyMesh buildTwilight() {
        SkyMesh mesh = new SkyMesh(TWILIGHT_HALF_COLUMNS * TWILIGHT_HALF_ROWS * 16);
        for (int row = -TWILIGHT_HALF_ROWS; row < TWILIGHT_HALF_ROWS; row++) {
            float v0 = (float) row / TWILIGHT_HALF_ROWS;
            float v1 = (float) (row + 1) / TWILIGHT_HALF_ROWS;
            double y0 = RADIUS * v0, y1 = RADIUS * v1;
            float bottom = twilightFalloff(v0), top = twilightFalloff(v1);
            for (int col = -TWILIGHT_HALF_COLUMNS; col < TWILIGHT_HALF_COLUMNS; col++) {
                float u0 = (float) col / TWILIGHT_HALF_COLUMNS;
                float u1 = (float) (col + 1) / TWILIGHT_HALF_COLUMNS;
                float yaw0 = u0 * (float) Math.toRadians(115);
                float yaw1 = u1 * (float) Math.toRadians(115);
                double x0 = RADIUS * MathHelper.cos(yaw0), z0 = RADIUS * MathHelper.sin(yaw0);
                double x1 = RADIUS * MathHelper.cos(yaw1), z1 = RADIUS * MathHelper.sin(yaw1);
                float left = twilightFalloff(u0), right = twilightFalloff(u1);
                mesh.vertex(x0, y0, z0, left, bottom);
                mesh.vertex(x1, y0, z1, right, bottom);
                mesh.vertex(x1, y1, z1, right, top);
                mesh.vertex(x0, y1, z0, left, top);
            }
        }
        return mesh;
    }

    private static float twilightFalloff(float offset) {
        float t = 1.0F - Math.abs(offset);
        return t * t * (3.0F - 2.0F * t);
    }

    public static void renderHorizonFog(float red, float green, float blue) {
        if (horizon == null) horizon = buildHorizon();
        horizon.tint(red, green, blue, 1.0F);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
        try {
            horizon.draw(OpenGlHelper.useVbo(), false);
        } finally {
            GlStateManager.resetColor();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
            GlStateManager.shadeModel(GL11.GL_FLAT);
        }
    }

    private static SkyMesh buildHorizon() {
        SkyMesh mesh = new SkyMesh(HORIZON_SEGMENTS * (HORIZON_ROWS + 1) * 4);
        double x0 = RADIUS, z0 = 0;
        for (int col = 1; col <= HORIZON_SEGMENTS; col++) {
            float yaw = (float) ((col % HORIZON_SEGMENTS) * (2.0D * Math.PI / HORIZON_SEGMENTS));
            double x1 = RADIUS * MathHelper.cos(yaw), z1 = RADIUS * MathHelper.sin(yaw);
            mesh.vertex(0, -RADIUS, 0, 1, 1);
            mesh.vertex(0, -RADIUS, 0, 1, 1);
            mesh.vertex(x1, 0, z1, 1, 1);
            mesh.vertex(x0, 0, z0, 1, 1);
            double y0 = 0;
            float alpha0 = 1;
            for (int row = 1; row <= HORIZON_ROWS; row++) {
                float offset = (float) row / HORIZON_ROWS;
                double y1 = HORIZON_HEIGHT * offset;
                float alpha1 = twilightFalloff(offset);
                mesh.vertex(x0, y0, z0, 1, alpha0);
                mesh.vertex(x1, y0, z1, 1, alpha0);
                mesh.vertex(x1, y1, z1, 1, alpha1);
                mesh.vertex(x0, y1, z0, 1, alpha1);
                y0 = y1;
                alpha0 = alpha1;
            }
            x0 = x1;
            z0 = z1;
        }
        return mesh;
    }

    public static void destroy() {
        if (twilight != null) twilight.destroy();
        if (horizon != null) horizon.destroy();
        twilight = null;
        horizon = null;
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
