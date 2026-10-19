package org.taumc.celeritas.impl.render.cloud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;

public final class CloudGeometryRenderer {
    private static final ResourceLocation CLOUD_TEXTURE = new ResourceLocation("textures/environment/clouds.png");
    private static final int CLOUD_RADIUS = 256;
    private static final int CLOUD_CELL_SIZE = 32;
    private static final int FANCY_CELL_SIZE = 8;
    private static final int FANCY_MIN_CELL = -3;
    private static final int FANCY_MAX_CELL = 4;
    private static final int FANCY_BOTTOM_LIST = 0;
    private static final int FANCY_TOP_LIST = 1;
    private static final int FANCY_X_SIDES_LIST = 2;
    private static final int FANCY_Z_SIDES_LIST = 3;
    private static final int FANCY_LIST_COUNT = 4;
    private static final double CLOUD_WRAP = 2048.0D;
    private static final double CLOUD_SPEED = 0.029999999329447746D;
    private static final double FAST_TEXTURE_SCALE = 1.0D / CLOUD_WRAP;
    private static final double FANCY_TEXTURE_SCALE = 1.0D / 256.0D;
    private static final float FANCY_EDGE_OFFSET = 1.0F / 1024.0F;
    private static int fastCloudDisplayList = -1;
    private static int fancyCloudDisplayLists = -1;
    private static VertexBuffer fastCloudVbo;
    private static VertexBuffer[] fancyCloudVbos;

    private CloudGeometryRenderer() {
    }

    public static void renderFast(float partialTicks, int pass, double cameraX, double cameraY, double cameraZ,
            int cloudTickCounter) {
        Minecraft minecraft = Minecraft.getMinecraft();
        beginCloudRendering(minecraft);

        Vec3d cloudColor = minecraft.world.getCloudColour(partialTicks);
        float red = (float) cloudColor.x;
        float green = (float) cloudColor.y;
        float blue = (float) cloudColor.z;
        if (pass != 2) {
            float transformedRed = (red * 30.0F + green * 59.0F + blue * 11.0F) / 100.0F;
            float transformedGreen = (red * 30.0F + green * 70.0F) / 100.0F;
            float transformedBlue = (red * 30.0F + blue * 70.0F) / 100.0F;
            red = transformedRed;
            green = transformedGreen;
            blue = transformedBlue;
        }

        double cloudX = cameraX + (cloudTickCounter + partialTicks) * CLOUD_SPEED;
        double cloudZ = cameraZ;
        cloudX -= MathHelper.floor(cloudX / CLOUD_WRAP) * CLOUD_WRAP;
        cloudZ -= MathHelper.floor(cloudZ / CLOUD_WRAP) * CLOUD_WRAP;
        float cloudY = CeleritasVintage.options().quality.getCloudHeight(minecraft.world.provider.getCloudHeight())
                - (float) cameraY + 0.33F;

        GlStateManager.color(red, green, blue, 0.8F);
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) (cloudX * FAST_TEXTURE_SCALE),
                (float) (cloudZ * FAST_TEXTURE_SCALE), 0.0F);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.translate(0.0F, cloudY, 0.0F);
        drawFastClouds();
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        endCloudRendering();
    }

    public static void renderFancy(float partialTicks, int pass, double cameraX, double cameraY, double cameraZ,
            int cloudTickCounter) {
        Minecraft minecraft = Minecraft.getMinecraft();
        beginCloudRendering(minecraft);

        Vec3d cloudColor = minecraft.world.getCloudColour(partialTicks);
        float red = (float) cloudColor.x;
        float green = (float) cloudColor.y;
        float blue = (float) cloudColor.z;
        if (pass != 2) {
            float transformedRed = (red * 30.0F + green * 59.0F + blue * 11.0F) / 100.0F;
            float transformedGreen = (red * 30.0F + green * 70.0F) / 100.0F;
            float transformedBlue = (red * 30.0F + blue * 70.0F) / 100.0F;
            red = transformedRed;
            green = transformedGreen;
            blue = transformedBlue;
        }

        double cloudX = (cameraX + (cloudTickCounter + partialTicks) * CLOUD_SPEED) / 12.0D;
        double cloudZ = cameraZ / 12.0D + 0.33D;
        cloudX -= MathHelper.floor(cloudX / CLOUD_WRAP) * CLOUD_WRAP;
        cloudZ -= MathHelper.floor(cloudZ / CLOUD_WRAP) * CLOUD_WRAP;
        int cloudFloorX = MathHelper.floor(cloudX);
        int cloudFloorZ = MathHelper.floor(cloudZ);
        float cloudFractionX = (float) (cloudX - cloudFloorX);
        float cloudFractionZ = (float) (cloudZ - cloudFloorZ);
        float cloudY = CeleritasVintage.options().quality.getCloudHeight(minecraft.world.provider.getCloudHeight())
                - (float) cameraY + 0.33F;

        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.translate((float) (cloudFloorX * FANCY_TEXTURE_SCALE),
                (float) (cloudFloorZ * FANCY_TEXTURE_SCALE), 0.0F);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.scale(12.0F, 1.0F, 12.0F);
        GlStateManager.translate(-cloudFractionX, cloudY, -cloudFractionZ);

        int displayLists = OpenGlHelper.useVbo() ? -1 : getFancyCloudDisplayLists();
        for (int cloudPass = 0; cloudPass < 2; cloudPass++) {
            applyFancyColorMask(cloudPass, pass);
            if (cloudY > -5.0F) {
                GlStateManager.color(red * 0.7F, green * 0.7F, blue * 0.7F, 0.8F);
                drawFancyClouds(displayLists, FANCY_BOTTOM_LIST);
            }
            if (cloudY <= 5.0F) {
                GlStateManager.color(red, green, blue, 0.8F);
                drawFancyClouds(displayLists, FANCY_TOP_LIST);
            }
            GlStateManager.color(red * 0.9F, green * 0.9F, blue * 0.9F, 0.8F);
            drawFancyClouds(displayLists, FANCY_X_SIDES_LIST);
            GlStateManager.color(red * 0.8F, green * 0.8F, blue * 0.8F, 0.8F);
            drawFancyClouds(displayLists, FANCY_Z_SIDES_LIST);
        }

        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        endCloudRendering();
    }

    public static void destroy() {
        if (fastCloudDisplayList >= 0) {
            GLAllocation.deleteDisplayLists(fastCloudDisplayList);
            fastCloudDisplayList = -1;
        }
        if (fancyCloudDisplayLists >= 0) {
            GLAllocation.deleteDisplayLists(fancyCloudDisplayLists, FANCY_LIST_COUNT);
            fancyCloudDisplayLists = -1;
        }
        if (fastCloudVbo != null) {
            fastCloudVbo.deleteGlBuffers();
            fastCloudVbo = null;
        }
        if (fancyCloudVbos != null) {
            for (VertexBuffer vertexBuffer : fancyCloudVbos) {
                if (vertexBuffer != null) {
                    vertexBuffer.deleteGlBuffers();
                }
            }
            fancyCloudVbos = null;
        }
    }

    private static void beginCloudRendering(Minecraft minecraft) {
        GlStateManager.disableCull();
        minecraft.getTextureManager().bindTexture(CLOUD_TEXTURE);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO);
    }

    private static void endCloudRendering() {
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.disableBlend();
        GlStateManager.enableCull();
    }

    private static void applyFancyColorMask(int cloudPass, int anaglyphPass) {
        if (cloudPass == 0) {
            GlStateManager.colorMask(false, false, false, false);
            return;
        }
        if (anaglyphPass == 0) {
            GlStateManager.colorMask(false, true, true, true);
        } else if (anaglyphPass == 1) {
            GlStateManager.colorMask(true, false, false, true);
        } else {
            GlStateManager.colorMask(true, true, true, true);
        }
    }

    private static int getFastCloudDisplayList() {
        if (fastCloudDisplayList < 0) {
            fastCloudDisplayList = GLAllocation.generateDisplayLists(1);
            GlStateManager.glNewList(fastCloudDisplayList, GL11.GL_COMPILE);
            buildFastClouds(Tessellator.getInstance().getBuffer());
            Tessellator.getInstance().draw();
            GlStateManager.glEndList();
        }
        return fastCloudDisplayList;
    }

    private static void drawFastClouds() {
        if (OpenGlHelper.useVbo()) {
            drawCloudVbo(getFastCloudVbo(), DefaultVertexFormats.POSITION_TEX, false);
        } else {
            GlStateManager.callList(getFastCloudDisplayList());
        }
    }

    private static void drawFancyClouds(int displayLists, int geometry) {
        if (OpenGlHelper.useVbo()) {
            drawCloudVbo(getFancyCloudVbos()[geometry], DefaultVertexFormats.POSITION_TEX_NORMAL, true);
        } else {
            GlStateManager.callList(displayLists + geometry);
        }
    }

    private static void drawCloudVbo(VertexBuffer vertexBuffer, VertexFormat vertexFormat, boolean normals) {
        int stride = vertexFormat.getSize();
        vertexBuffer.bindBuffer();
        GlStateManager.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GlStateManager.glVertexPointer(3, GL11.GL_FLOAT, stride, 0);
        OpenGlHelper.setClientActiveTexture(OpenGlHelper.defaultTexUnit);
        GlStateManager.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GlStateManager.glTexCoordPointer(2, GL11.GL_FLOAT, stride, 12);
        if (normals) {
            GlStateManager.glEnableClientState(GL11.GL_NORMAL_ARRAY);
            GL11.glNormalPointer(GL11.GL_BYTE, stride, 20L);
        }
        vertexBuffer.drawArrays(GL11.GL_QUADS);
        vertexBuffer.unbindBuffer();
        if (normals) {
            GlStateManager.glDisableClientState(GL11.GL_NORMAL_ARRAY);
        }
        GlStateManager.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GlStateManager.glDisableClientState(GL11.GL_VERTEX_ARRAY);
    }

    private static VertexBuffer getFastCloudVbo() {
        if (fastCloudVbo == null) {
            BufferBuilder buffer = Tessellator.getInstance().getBuffer();
            buildFastClouds(buffer);
            fastCloudVbo = uploadCloudVbo(buffer, DefaultVertexFormats.POSITION_TEX);
        }
        return fastCloudVbo;
    }

    private static VertexBuffer[] getFancyCloudVbos() {
        if (fancyCloudVbos == null) {
            fancyCloudVbos = new VertexBuffer[FANCY_LIST_COUNT];
            BufferBuilder buffer = Tessellator.getInstance().getBuffer();
            buildFancyHorizontalClouds(buffer, false);
            fancyCloudVbos[FANCY_BOTTOM_LIST] = uploadCloudVbo(buffer, DefaultVertexFormats.POSITION_TEX_NORMAL);
            buildFancyHorizontalClouds(buffer, true);
            fancyCloudVbos[FANCY_TOP_LIST] = uploadCloudVbo(buffer, DefaultVertexFormats.POSITION_TEX_NORMAL);
            buildFancyXCloudSides(buffer);
            fancyCloudVbos[FANCY_X_SIDES_LIST] = uploadCloudVbo(buffer, DefaultVertexFormats.POSITION_TEX_NORMAL);
            buildFancyZCloudSides(buffer);
            fancyCloudVbos[FANCY_Z_SIDES_LIST] = uploadCloudVbo(buffer, DefaultVertexFormats.POSITION_TEX_NORMAL);
        }
        return fancyCloudVbos;
    }

    private static VertexBuffer uploadCloudVbo(BufferBuilder buffer, VertexFormat vertexFormat) {
        buffer.finishDrawing();
        buffer.reset();
        VertexBuffer vertexBuffer = new VertexBuffer(vertexFormat);
        vertexBuffer.bufferData(buffer.getByteBuffer());
        return vertexBuffer;
    }

    private static int getFancyCloudDisplayLists() {
        if (fancyCloudDisplayLists < 0) {
            fancyCloudDisplayLists = GLAllocation.generateDisplayLists(FANCY_LIST_COUNT);
            compileFancyList(fancyCloudDisplayLists + FANCY_BOTTOM_LIST, FANCY_BOTTOM_LIST);
            compileFancyList(fancyCloudDisplayLists + FANCY_TOP_LIST, FANCY_TOP_LIST);
            compileFancyList(fancyCloudDisplayLists + FANCY_X_SIDES_LIST, FANCY_X_SIDES_LIST);
            compileFancyList(fancyCloudDisplayLists + FANCY_Z_SIDES_LIST, FANCY_Z_SIDES_LIST);
        }
        return fancyCloudDisplayLists;
    }

    private static void compileFancyList(int displayList, int geometry) {
        GlStateManager.glNewList(displayList, GL11.GL_COMPILE);
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        if (geometry == FANCY_BOTTOM_LIST) {
            buildFancyHorizontalClouds(buffer, false);
        } else if (geometry == FANCY_TOP_LIST) {
            buildFancyHorizontalClouds(buffer, true);
        } else if (geometry == FANCY_X_SIDES_LIST) {
            buildFancyXCloudSides(buffer);
        } else {
            buildFancyZCloudSides(buffer);
        }
        Tessellator.getInstance().draw();
        GlStateManager.glEndList();
    }

    private static void buildFastClouds(BufferBuilder buffer) {
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        for (int x = -CLOUD_RADIUS; x < CLOUD_RADIUS; x += CLOUD_CELL_SIZE) {
            for (int z = -CLOUD_RADIUS; z < CLOUD_RADIUS; z += CLOUD_CELL_SIZE) {
                int maxX = x + CLOUD_CELL_SIZE;
                int maxZ = z + CLOUD_CELL_SIZE;
                buffer.pos(x, 0.0D, maxZ).tex(x * FAST_TEXTURE_SCALE, maxZ * FAST_TEXTURE_SCALE).endVertex();
                buffer.pos(maxX, 0.0D, maxZ).tex(maxX * FAST_TEXTURE_SCALE, maxZ * FAST_TEXTURE_SCALE).endVertex();
                buffer.pos(maxX, 0.0D, z).tex(maxX * FAST_TEXTURE_SCALE, z * FAST_TEXTURE_SCALE).endVertex();
                buffer.pos(x, 0.0D, z).tex(x * FAST_TEXTURE_SCALE, z * FAST_TEXTURE_SCALE).endVertex();
            }
        }
    }

    private static void buildFancyHorizontalClouds(BufferBuilder buffer, boolean top) {
        float y = top ? 4.0F - FANCY_EDGE_OFFSET : 0.0F;
        float normalY = top ? 1.0F : -1.0F;
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_NORMAL);
        for (int cellX = FANCY_MIN_CELL; cellX <= FANCY_MAX_CELL; cellX++) {
            for (int cellZ = FANCY_MIN_CELL; cellZ <= FANCY_MAX_CELL; cellZ++) {
                float x = cellX * FANCY_CELL_SIZE;
                float z = cellZ * FANCY_CELL_SIZE;
                float maxX = x + FANCY_CELL_SIZE;
                float maxZ = z + FANCY_CELL_SIZE;
                buffer.pos(x, y, maxZ).tex(x * FANCY_TEXTURE_SCALE, maxZ * FANCY_TEXTURE_SCALE)
                        .normal(0.0F, normalY, 0.0F).endVertex();
                buffer.pos(maxX, y, maxZ).tex(maxX * FANCY_TEXTURE_SCALE, maxZ * FANCY_TEXTURE_SCALE)
                        .normal(0.0F, normalY, 0.0F).endVertex();
                buffer.pos(maxX, y, z).tex(maxX * FANCY_TEXTURE_SCALE, z * FANCY_TEXTURE_SCALE)
                        .normal(0.0F, normalY, 0.0F).endVertex();
                buffer.pos(x, y, z).tex(x * FANCY_TEXTURE_SCALE, z * FANCY_TEXTURE_SCALE)
                        .normal(0.0F, normalY, 0.0F).endVertex();
            }
        }
    }

    private static void buildFancyXCloudSides(BufferBuilder buffer) {
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_NORMAL);
        for (int cellX = FANCY_MIN_CELL; cellX <= FANCY_MAX_CELL; cellX++) {
            for (int cellZ = FANCY_MIN_CELL; cellZ <= FANCY_MAX_CELL; cellZ++) {
                float x = cellX * FANCY_CELL_SIZE;
                float z = cellZ * FANCY_CELL_SIZE;
                float maxZ = z + FANCY_CELL_SIZE;
                if (cellX > -1) {
                    for (int strip = 0; strip < FANCY_CELL_SIZE; strip++) {
                        float sideX = x + strip;
                        float textureX = (x + strip + 0.5F) * (float) FANCY_TEXTURE_SCALE;
                        buffer.pos(sideX, 0.0D, maxZ).tex(textureX, maxZ * FANCY_TEXTURE_SCALE)
                                .normal(-1.0F, 0.0F, 0.0F).endVertex();
                        buffer.pos(sideX, 4.0D, maxZ).tex(textureX, maxZ * FANCY_TEXTURE_SCALE)
                                .normal(-1.0F, 0.0F, 0.0F).endVertex();
                        buffer.pos(sideX, 4.0D, z).tex(textureX, z * FANCY_TEXTURE_SCALE)
                                .normal(-1.0F, 0.0F, 0.0F).endVertex();
                        buffer.pos(sideX, 0.0D, z).tex(textureX, z * FANCY_TEXTURE_SCALE)
                                .normal(-1.0F, 0.0F, 0.0F).endVertex();
                    }
                }
                if (cellX <= 1) {
                    for (int strip = 0; strip < FANCY_CELL_SIZE; strip++) {
                        float sideX = x + strip + 1.0F - FANCY_EDGE_OFFSET;
                        float textureX = (x + strip + 0.5F) * (float) FANCY_TEXTURE_SCALE;
                        buffer.pos(sideX, 0.0D, maxZ).tex(textureX, maxZ * FANCY_TEXTURE_SCALE)
                                .normal(1.0F, 0.0F, 0.0F).endVertex();
                        buffer.pos(sideX, 4.0D, maxZ).tex(textureX, maxZ * FANCY_TEXTURE_SCALE)
                                .normal(1.0F, 0.0F, 0.0F).endVertex();
                        buffer.pos(sideX, 4.0D, z).tex(textureX, z * FANCY_TEXTURE_SCALE)
                                .normal(1.0F, 0.0F, 0.0F).endVertex();
                        buffer.pos(sideX, 0.0D, z).tex(textureX, z * FANCY_TEXTURE_SCALE)
                                .normal(1.0F, 0.0F, 0.0F).endVertex();
                    }
                }
            }
        }
    }

    private static void buildFancyZCloudSides(BufferBuilder buffer) {
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_NORMAL);
        for (int cellX = FANCY_MIN_CELL; cellX <= FANCY_MAX_CELL; cellX++) {
            for (int cellZ = FANCY_MIN_CELL; cellZ <= FANCY_MAX_CELL; cellZ++) {
                float x = cellX * FANCY_CELL_SIZE;
                float z = cellZ * FANCY_CELL_SIZE;
                float maxX = x + FANCY_CELL_SIZE;
                if (cellZ > -1) {
                    for (int strip = 0; strip < FANCY_CELL_SIZE; strip++) {
                        float sideZ = z + strip;
                        float textureZ = (z + strip + 0.5F) * (float) FANCY_TEXTURE_SCALE;
                        buffer.pos(x, 4.0D, sideZ).tex(x * FANCY_TEXTURE_SCALE, textureZ)
                                .normal(0.0F, 0.0F, -1.0F).endVertex();
                        buffer.pos(maxX, 4.0D, sideZ).tex(maxX * FANCY_TEXTURE_SCALE, textureZ)
                                .normal(0.0F, 0.0F, -1.0F).endVertex();
                        buffer.pos(maxX, 0.0D, sideZ).tex(maxX * FANCY_TEXTURE_SCALE, textureZ)
                                .normal(0.0F, 0.0F, -1.0F).endVertex();
                        buffer.pos(x, 0.0D, sideZ).tex(x * FANCY_TEXTURE_SCALE, textureZ)
                                .normal(0.0F, 0.0F, -1.0F).endVertex();
                    }
                }
                if (cellZ <= 1) {
                    for (int strip = 0; strip < FANCY_CELL_SIZE; strip++) {
                        float sideZ = z + strip + 1.0F - FANCY_EDGE_OFFSET;
                        float textureZ = (z + strip + 0.5F) * (float) FANCY_TEXTURE_SCALE;
                        buffer.pos(x, 4.0D, sideZ).tex(x * FANCY_TEXTURE_SCALE, textureZ)
                                .normal(0.0F, 0.0F, 1.0F).endVertex();
                        buffer.pos(maxX, 4.0D, sideZ).tex(maxX * FANCY_TEXTURE_SCALE, textureZ)
                                .normal(0.0F, 0.0F, 1.0F).endVertex();
                        buffer.pos(maxX, 0.0D, sideZ).tex(maxX * FANCY_TEXTURE_SCALE, textureZ)
                                .normal(0.0F, 0.0F, 1.0F).endVertex();
                        buffer.pos(x, 0.0D, sideZ).tex(x * FANCY_TEXTURE_SCALE, textureZ)
                                .normal(0.0F, 0.0F, 1.0F).endVertex();
                    }
                }
            }
        }
    }
}
