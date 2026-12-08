package org.taumc.celeritas.impl.render.cloud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.common.ForgeModContainer;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;

import javax.imageio.ImageIO;
import java.io.IOException;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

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
    private static final VertexBuffer[] meshFaceVbos = new VertexBuffer[CloudMesh.FACE_COUNT];
    private static VertexBuffer shaderFastVbo;
    private static CloudMesh cloudMesh;
    private static boolean triedCloudTexture;
    private static int shaderFastX = Integer.MIN_VALUE;
    private static int shaderFastZ = Integer.MIN_VALUE;
    private static int meshFancyX = Integer.MIN_VALUE;
    private static int meshFancyZ = Integer.MIN_VALUE;
    private static int meshRadius;
    private static boolean meshFacesMerged;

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

    public static boolean renderCloudMesh(boolean fancy, boolean shaderLighting, float partialTicks, int pass,
            double cameraX, double cameraY, double cameraZ, int cloudTickCounter) {
        if (!OpenGlHelper.useVbo()) return false;

        Minecraft minecraft = Minecraft.getMinecraft();
        double cloudX = cameraX + (cloudTickCounter + (double) partialTicks) * CLOUD_SPEED;
        double cloudZ = cameraZ;
        if (fancy) {
            cloudX /= 12.0;
            cloudZ = cloudZ / 12.0 + 0.33;
        }
        int anchorX = cloudAnchor(cloudX, fancy);
        int anchorZ = cloudAnchor(cloudZ, fancy);
        if (fancy) {
            if (!loadCloudTexture(minecraft)) return false;
            int radius = !shaderLighting && ForgeModContainer.forgeCloudsEnabled
                    ? Math.ceilDiv(minecraft.gameSettings.renderDistanceChunks * 32, 12) : CloudMesh.DEFAULT_RADIUS;
            if (anchorX != meshFancyX || anchorZ != meshFancyZ || radius != meshRadius || meshFacesMerged != shaderLighting) {
                rebuildFancyCloudMesh(anchorX, anchorZ, radius, shaderLighting);
            }
        } else if (anchorX != shaderFastX || anchorZ != shaderFastZ) {
            rebuildFastShaderClouds(anchorX, anchorZ);
        }

        Vec3d tint = minecraft.world.getCloudColour(partialTicks);
        float red = (float) tint.x;
        float green = (float) tint.y;
        float blue = (float) tint.z;
        if (pass != 2) {
            red = (float) ((tint.x * 30 + tint.y * 59 + tint.z * 11) / 100);
            green = (float) ((tint.x * 30 + tint.y * 70) / 100);
            blue = (float) ((tint.x * 30 + tint.z * 70) / 100);
        }
        float height = CeleritasVintage.options().quality.getCloudHeight(minecraft.world.provider.getCloudHeight())
                - (float) cameraY + 0.33F;
        float previousBlockLight = OpenGlHelper.lastBrightnessX;
        float previousSkyLight = OpenGlHelper.lastBrightnessY;
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        beginCloudRendering(minecraft);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        try {
            float scale = fancy ? 12.0F : 1.0F;
            GlStateManager.translate((float) (anchorX - cloudX) * scale, height, (float) (anchorZ - cloudZ) * scale);
            if (shaderLighting) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 0.0F, 240.0F);
            if (!fancy) {
                GlStateManager.color(red, green, blue, CloudMesh.OPACITY);
                drawCloudVbo(shaderFastVbo, DefaultVertexFormats.POSITION_TEX_NORMAL, true);
            } else {
                for (int layer = 0; layer < 2; layer++) {
                    applyFancyColorMask(layer, pass);
                    if (height > -4.0F) drawCloudMeshFace(CloudMesh.BOTTOM, red, green, blue, 0.7F);
                    if (height <= 0.0F) drawCloudMeshFace(CloudMesh.TOP, red, green, blue, 1.0F);
                    drawCloudMeshFace(CloudMesh.X, red, green, blue, 0.9F);
                    drawCloudMeshFace(CloudMesh.Z, red, green, blue, 0.8F);
                }
            }
        } finally {
            if (fancy) applyFancyColorMask(1, pass);
            if (shaderLighting) {
                OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, previousBlockLight, previousSkyLight);
            }
            GlStateManager.popMatrix();
            endCloudRendering();
        }
        return true;
    }

    private static boolean loadCloudTexture(Minecraft minecraft) {
        if (!triedCloudTexture) {
            triedCloudTexture = true;
            try (IResource resource = minecraft.getResourceManager().getResource(CLOUD_TEXTURE)) {
                var image = ImageIO.read(resource.getInputStream());
                if (image == null) throw new IOException("Unsupported cloud texture image");
                cloudMesh = new CloudMesh(image);
            } catch (IOException e) {
                IRIS_LOGGER.warn("Could not read the cloud texture for cached clouds", e);
            }
        }
        return cloudMesh != null;
    }

    private static int cloudAnchor(double coordinate, boolean fancy) {
        int cell = MathHelper.floor(coordinate);
        return fancy ? CloudMesh.anchor(cell) : Math.floorDiv(cell, CLOUD_CELL_SIZE) * CLOUD_CELL_SIZE;
    }

    private static void rebuildFastShaderClouds(int x, int z) {
        int textureX = Math.floorMod(x, (int) CLOUD_WRAP);
        int textureZ = Math.floorMod(z, (int) CLOUD_WRAP);
        int min = -CLOUD_RADIUS;
        int max = CLOUD_RADIUS + CLOUD_CELL_SIZE;
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_NORMAL);
        putCloudMeshVertex(buffer, min, 0, max, textureX + min, textureZ + max, 0, 1, 0, FAST_TEXTURE_SCALE);
        putCloudMeshVertex(buffer, max, 0, max, textureX + max, textureZ + max, 0, 1, 0, FAST_TEXTURE_SCALE);
        putCloudMeshVertex(buffer, max, 0, min, textureX + max, textureZ + min, 0, 1, 0, FAST_TEXTURE_SCALE);
        putCloudMeshVertex(buffer, min, 0, min, textureX + min, textureZ + min, 0, 1, 0, FAST_TEXTURE_SCALE);
        shaderFastVbo = uploadMeshVbo(buffer, shaderFastVbo);
        shaderFastX = x;
        shaderFastZ = z;
    }

    private static void rebuildFancyCloudMesh(int x, int z, int radius, boolean mergeFaces) {
        int textureX = CloudMesh.wrap(x);
        int textureZ = CloudMesh.wrap(z);
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        for (int i = 0; i < meshFaceVbos.length; i++) {
            int face = i;
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_NORMAL);
            cloudMesh.emit(textureX, textureZ, radius, face, mergeFaces, (x0, z0, x1, z1, direction) ->
                    putFancyCloudFace(buffer, face, textureX, textureZ, x0, z0, x1, z1, direction));
            meshFaceVbos[i] = uploadMeshVbo(buffer, meshFaceVbos[i]);
        }
        meshFancyX = x;
        meshFancyZ = z;
        meshRadius = radius;
        meshFacesMerged = mergeFaces;
    }

    private static void putFancyCloudFace(BufferBuilder buffer, int face, int textureX, int textureZ,
            int x0, int z0, int x1, int z1, int direction) {
        if (face == CloudMesh.X) {
            int x = direction > 0 ? x1 : x0;
            double u = textureX + x0 + 0.5;
            int from = direction > 0 ? z1 : z0;
            int to = direction > 0 ? z0 : z1;
            putFancyCloudVertex(buffer, x, 0, from, u, textureZ + from, direction, 0, 0);
            putFancyCloudVertex(buffer, x, 0, to, u, textureZ + to, direction, 0, 0);
            putFancyCloudVertex(buffer, x, 4, to, u, textureZ + to, direction, 0, 0);
            putFancyCloudVertex(buffer, x, 4, from, u, textureZ + from, direction, 0, 0);
        } else if (face == CloudMesh.Z) {
            int z = direction > 0 ? z1 : z0;
            double v = textureZ + z0 + 0.5;
            int from = direction > 0 ? x0 : x1;
            int to = direction > 0 ? x1 : x0;
            putFancyCloudVertex(buffer, from, 0, z, textureX + from, v, 0, 0, direction);
            putFancyCloudVertex(buffer, to, 0, z, textureX + to, v, 0, 0, direction);
            putFancyCloudVertex(buffer, to, 4, z, textureX + to, v, 0, 0, direction);
            putFancyCloudVertex(buffer, from, 4, z, textureX + from, v, 0, 0, direction);
        } else {
            int y = direction > 0 ? 4 : 0;
            int from = direction > 0 ? z1 : z0;
            int to = direction > 0 ? z0 : z1;
            putFancyCloudVertex(buffer, x0, y, from, textureX + x0, textureZ + from, 0, direction, 0);
            putFancyCloudVertex(buffer, x1, y, from, textureX + x1, textureZ + from, 0, direction, 0);
            putFancyCloudVertex(buffer, x1, y, to, textureX + x1, textureZ + to, 0, direction, 0);
            putFancyCloudVertex(buffer, x0, y, to, textureX + x0, textureZ + to, 0, direction, 0);
        }
    }

    private static void putFancyCloudVertex(BufferBuilder buffer, int x, int y, int z, double u, double v,
            int nx, int ny, int nz) {
        putCloudMeshVertex(buffer, x * 12, y, z * 12, u, v, nx, ny, nz, FANCY_TEXTURE_SCALE);
    }

    private static void putCloudMeshVertex(BufferBuilder buffer, int x, int y, int z, double u, double v,
            int nx, int ny, int nz, double uvScale) {
        buffer.pos(x, y, z).tex(u * uvScale, v * uvScale).normal(nx, ny, nz).endVertex();
    }

    private static VertexBuffer uploadMeshVbo(BufferBuilder buffer, VertexBuffer vbo) {
        int count = buffer.getVertexCount();
        buffer.finishDrawing();
        buffer.reset();
        if (count == 0) {
            if (vbo != null) vbo.deleteGlBuffers();
            return null;
        }
        if (vbo == null) vbo = new VertexBuffer(DefaultVertexFormats.POSITION_TEX_NORMAL);
        vbo.bufferData(buffer.getByteBuffer());
        return vbo;
    }

    private static void drawCloudMeshFace(int face, float red, float green, float blue, float shade) {
        VertexBuffer vbo = meshFaceVbos[face];
        if (vbo == null) return;
        GlStateManager.color(red * shade, green * shade, blue * shade, CloudMesh.OPACITY);
        drawCloudVbo(vbo, DefaultVertexFormats.POSITION_TEX_NORMAL, true);
    }

    public static void reloadCloudTexture() {
        cloudMesh = null;
        triedCloudTexture = false;
        meshFancyX = Integer.MIN_VALUE;
        meshFancyZ = Integer.MIN_VALUE;
    }

    public static void destroy() {
        reloadCloudTexture();
        shaderFastX = Integer.MIN_VALUE;
        shaderFastZ = Integer.MIN_VALUE;
        if (shaderFastVbo != null) {
            shaderFastVbo.deleteGlBuffers();
            shaderFastVbo = null;
        }
        for (int i = 0; i < meshFaceVbos.length; i++) {
            if (meshFaceVbos[i] != null) {
                meshFaceVbos[i].deleteGlBuffers();
                meshFaceVbos[i] = null;
            }
        }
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
