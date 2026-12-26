package org.taumc.celeritas.impl.render.sky.custom;

import java.util.List;
import net.irisshaders.iris.gl.blending.BlendModeStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.Biome;
import org.lwjgl.opengl.GL11;

public final class CustomSkyRenderer {
    private static final BlockPos.MutableBlockPos CAMERA_POSITION = new BlockPos.MutableBlockPos();
    private static final CustomSkyClock ROTATION_CLOCK = new CustomSkyClock();
    private static WorldClient world;
    private static List<CustomSkyResources.Layer> layers = List.of();
    private static CustomSkyTransition[] transitions = new CustomSkyTransition[0];
    private static float[] layerBrightness = new float[0];
    private static boolean visibleLayers;
    private static CustomSkyResources.Layer sun;
    private static CustomSkyResources.Layer moon;
    private static CustomSkyTransition sunTransition = new CustomSkyTransition();
    private static CustomSkyTransition moonTransition = new CustomSkyTransition();
    private static Biome biome;
    private static int biomeId;
    private static String biomeResourceId;
    private static String biomeName;
    private static double height;
    private static long worldTime;
    private static float partialTicks;
    private static float rain;
    private static float thunder;
    private static float celestialAngle;
    private static long frameTime;

    private CustomSkyRenderer() {
    }

    public static void clear() {
        world = null;
        layers = List.of();
        transitions = new CustomSkyTransition[0];
        layerBrightness = new float[0];
        visibleLayers = false;
        sun = moon = null;
        biome = null;
        ROTATION_CLOCK.reset();
    }

    public static void beginFrame(WorldClient currentWorld, float tickDelta) {
        visibleLayers = false;
        int dimension = currentWorld.provider.getDimension();
        List<CustomSkyResources.Layer> currentLayers = CustomSkyResources.layers(dimension);
        CustomSkyResources.Layer currentSun = CustomSkyResources.celestial(dimension, false);
        CustomSkyResources.Layer currentMoon = CustomSkyResources.celestial(dimension, true);
        if (world != currentWorld || layers != currentLayers || sun != currentSun || moon != currentMoon) {
            world = currentWorld;
            layers = currentLayers;
            sun = currentSun;
            moon = currentMoon;
            transitions = new CustomSkyTransition[layers.size()];
            layerBrightness = new float[layers.size()];
            for (int i = 0; i < transitions.length; i++) transitions[i] = new CustomSkyTransition();
            sunTransition = new CustomSkyTransition();
            moonTransition = new CustomSkyTransition();
            biome = null;
            ROTATION_CLOCK.reset();
        }
        if (layers.isEmpty() && sun == null && moon == null) return;
        Entity camera = Minecraft.getMinecraft().getRenderViewEntity();
        if (camera == null) return;
        double x = camera.prevPosX + (camera.posX - camera.prevPosX) * tickDelta;
        height = camera.prevPosY + (camera.posY - camera.prevPosY) * tickDelta;
        double z = camera.prevPosZ + (camera.posZ - camera.prevPosZ) * tickDelta;
        CAMERA_POSITION.setPos(x, height, z);
        Biome currentBiome = currentWorld.getBiome(CAMERA_POSITION);
        if (biome != currentBiome) {
            biome = currentBiome;
            biomeId = Biome.getIdForBiome(biome);
            ResourceLocation id = biome.getRegistryName();
            biomeResourceId = id == null ? "" : id.toString();
            biomeName = biome.getBiomeName();
        }
        worldTime = currentWorld.getWorldTime();
        partialTicks = tickDelta;
        rain = currentWorld.getRainStrength(tickDelta);
        thunder = currentWorld.getThunderStrength(tickDelta);
        frameTime = System.nanoTime();
        if (!layers.isEmpty()) {
            ROTATION_CLOCK.update(worldTime, currentWorld.getTotalWorldTime(), tickDelta, frameTime,
                    Minecraft.getMinecraft().isGamePaused(), currentWorld.getGameRules().getBoolean("doDaylightCycle"));
            celestialAngle = currentWorld.provider.calculateCelestialAngle(
                    ROTATION_CLOCK.worldTime(), ROTATION_CLOCK.partialTicks());
            for (int i = 0; i < layers.size(); i++) {
                layerBrightness[i] = brightness(layers.get(i).settings(), transitions[i]);
                visibleLayers |= layerBrightness[i] > 0.0F;
            }
        }
    }

    public static boolean hasLayers() {
        return visibleLayers;
    }

    public static boolean hidesVanillaStars() {
        return !layers.isEmpty();
    }

    public static ResourceLocation celestialTexture(ResourceLocation fallback, boolean isMoon) {
        CustomSkyResources.Layer layer = isMoon ? moon : sun;
        return layer == null ? fallback : layer.texture();
    }

    private static float brightness(CustomSkyLayer settings, CustomSkyTransition transition) {
        boolean matches = settings.matches(biomeId, biomeResourceId, biomeName, height);
        return transition.value(matches, frameTime, settings.transition)
                * settings.brightness(worldTime, partialTicks, rain, thunder);
    }

    public static void render(boolean standalone) {
        if (!hasLayers()) return;
        Minecraft minecraft = Minecraft.getMinecraft();
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depthMask = GlStateManager.depthState.maskEnabled;
        var textureState = GlStateManager.textureState[GlStateManager.activeTextureUnit];
        int texture = textureState.textureName;
        boolean enableTexture = standalone && !textureState.texture2DState.currentState;
        boolean fog = standalone && GlStateManager.fogState.fog.currentState;
        boolean alpha = standalone && GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        boolean manageBlend = !BlendModeStorage.isBlendLocked();
        var blend = GlStateManager.blendState;
        boolean blending = blend.blend.currentState;
        int src = blend.srcFactor, dst = blend.dstFactor;
        int srcAlpha = blend.srcFactorAlpha, dstAlpha = blend.dstFactorAlpha;
        if (enableTexture) GlStateManager.enableTexture2D();
        if (fog) GlStateManager.disableFog();
        if (alpha) GlStateManager.disableAlpha();
        GlStateManager.depthMask(false);
        GlStateManager.disableCull();
        try {
            for (int i = 0; i < layers.size(); i++) {
                float brightness = layerBrightness[i];
                if (brightness <= 0.0F) continue;
                CustomSkyResources.Layer layer = layers.get(i);
                CustomSkyLayer settings = layer.settings();
                minecraft.getTextureManager().bindTexture(layer.texture());
                applyBlend(settings.blend, brightness, manageBlend);
                GlStateManager.pushMatrix();
                try {
                    if (settings.rotate) {
                        GlStateManager.rotate(settings.rotation(ROTATION_CLOCK.worldTime(),
                                ROTATION_CLOCK.partialTicks(), celestialAngle), settings.axisX, settings.axisY, settings.axisZ);
                    }
                    drawCube();
                } finally {
                    GlStateManager.popMatrix();
                }
            }
        } finally {
            GlStateManager.bindTexture(texture);
            if (enableTexture) GlStateManager.disableTexture2D();
            if (manageBlend) {
                GlStateManager.tryBlendFuncSeparate(src, dst, srcAlpha, dstAlpha);
                if (blending) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
            }
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.depthMask(depthMask);
            if (cull) GlStateManager.enableCull();
            if (alpha) GlStateManager.enableAlpha();
            if (fog) GlStateManager.enableFog();
        }
    }

    public static void drawCelestial(Tessellator tessellator, boolean isMoon) {
        CustomSkyResources.Layer layer = isMoon ? moon : sun;
        if (layer == null || biome == null) {
            tessellator.draw();
            return;
        }
        float brightness = brightness(layer.settings(), isMoon ? moonTransition : sunTransition);
        if (brightness <= 0.0F) {
            tessellator.getBuffer().finishDrawing();
            tessellator.getBuffer().reset();
            return;
        }
        boolean manageBlend = !BlendModeStorage.isBlendLocked();
        applyBlend(layer.settings().blend, brightness, manageBlend);
        try {
            tessellator.draw();
        } finally {
            if (manageBlend) {
                GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO);
                GlStateManager.enableBlend();
            }
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F - rain);
        }
    }

    private static void applyBlend(CustomSkyLayer.Blend blend, float brightness, boolean manageBlend) {
        if (blend == CustomSkyLayer.Blend.REPLACE) {
            if (manageBlend) GlStateManager.disableBlend();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            return;
        }
        int source;
        int destination;
        switch (blend) {
            case ALPHA -> {
                source = GL11.GL_SRC_ALPHA;
                destination = GL11.GL_ONE_MINUS_SRC_ALPHA;
            }
            case ADD -> {
                source = GL11.GL_SRC_ALPHA;
                destination = GL11.GL_ONE;
            }
            case SUBTRACT -> {
                source = GL11.GL_ONE_MINUS_DST_COLOR;
                destination = GL11.GL_ZERO;
            }
            case MULTIPLY -> {
                source = GL11.GL_DST_COLOR;
                destination = GL11.GL_ONE_MINUS_SRC_ALPHA;
            }
            case DODGE -> {
                source = GL11.GL_ONE;
                destination = GL11.GL_ONE;
            }
            case BURN -> {
                source = GL11.GL_ZERO;
                destination = GL11.GL_ONE_MINUS_SRC_COLOR;
            }
            case SCREEN -> {
                source = GL11.GL_ONE;
                destination = GL11.GL_ONE_MINUS_SRC_COLOR;
            }
            case OVERLAY -> {
                source = GL11.GL_DST_COLOR;
                destination = GL11.GL_SRC_COLOR;
            }
            default -> throw new IllegalArgumentException("Unsupported sky blend: " + blend);
        }
        if (manageBlend) {
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(source, destination);
        }
        if (blend == CustomSkyLayer.Blend.ADD || blend == CustomSkyLayer.Blend.ALPHA) {
            GlStateManager.color(1.0F, 1.0F, 1.0F, brightness);
        } else {
            GlStateManager.color(brightness, brightness, brightness,
                    blend == CustomSkyLayer.Blend.MULTIPLY ? brightness : 1.0F);
        }
    }

    private static void drawCube() {
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        face(buffer, 0, -16, -16, -16, 16, -16, -16, 16, -16, 16, -16, -16, 16);
        face(buffer, 1, -16, 16, 16, 16, 16, 16, 16, 16, -16, -16, 16, -16);
        face(buffer, 2, 16, 16, 16, -16, 16, 16, -16, -16, 16, 16, -16, 16);
        face(buffer, 3, -16, 16, 16, -16, 16, -16, -16, -16, -16, -16, -16, 16);
        face(buffer, 4, -16, 16, -16, 16, 16, -16, 16, -16, -16, -16, -16, -16);
        face(buffer, 5, 16, 16, -16, 16, 16, 16, 16, -16, 16, 16, -16, -16);
        tessellator.draw();
    }

    private static void face(BufferBuilder buffer, int tile,
            double x0, double y0, double z0, double x1, double y1, double z1,
            double x2, double y2, double z2, double x3, double y3, double z3) {
        double u0 = (tile % 3) / 3.0D;
        double v0 = (tile / 3) / 2.0D;
        double u1 = u0 + 1.0D / 3.0D;
        double v1 = v0 + 0.5D;
        buffer.pos(x0, y0, z0).tex(u0, v0).endVertex();
        buffer.pos(x1, y1, z1).tex(u1, v0).endVertex();
        buffer.pos(x2, y2, z2).tex(u1, v1).endVertex();
        buffer.pos(x3, y3, z3).tex(u0, v1).endVertex();
    }
}
