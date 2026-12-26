package org.taumc.celeritas.impl.render.terrain;

import net.irisshaders.iris.texture.TextureTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BakedQuadRetextured;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.FallbackResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.compat.citnbt.CitResources;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.gui.SodiumGameOptions;
import org.taumc.celeritas.impl.render.model.DisplayListState;
import org.taumc.celeritas.impl.render.terrain.sprite.SpriteUtil;
import org.taumc.celeritas.impl.shader.pbr.VintageSimpleTexture;
import org.taumc.celeritas.mixin.shaders.accessor.MixinRenderManagerAccessor;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public final class EmissiveTextures {
    private static final Map<String, TextureAtlasSprite> SPRITES = new HashMap<>();
    private static final Map<BakedQuad, BakedQuad> QUADS = new IdentityHashMap<>();
    private static final Map<ResourceLocation, SimpleTexture> STANDALONE = new HashMap<>();
    private static int standaloneGeneration;
    private static boolean renderingTileModel;
    private static Suffix suffix;
    private static TerrainUsage terrainUsage;

    private EmissiveTextures() {
    }

    public static boolean hasOverlays() {
        return !SPRITES.isEmpty();
    }

    public static final class TerrainUsage {
        private volatile boolean used;

        public void markUsed() {
            used = true;
        }

        boolean used() {
            return used;
        }
    }

    public static TerrainUsage terrainUsage() {
        return terrainUsage;
    }

    public record Overlay(TextureAtlasSprite sprite, float scaleU, float scaleV, float offsetU, float offsetV) {
        static Overlay create(TextureAtlasSprite base, TextureAtlasSprite sprite) {
            float scaleU = (float) sprite.getIconWidth() / base.getIconWidth();
            float scaleV = (float) sprite.getIconHeight() / base.getIconHeight();
            return new Overlay(sprite, scaleU, scaleV, sprite.getMinU() - base.getMinU() * scaleU,
                    sprite.getMinV() - base.getMinV() * scaleV);
        }
    }

    public static boolean hasTexture(IResourceManager resources, ResourceLocation location) {
        if (location.getPath().contains("..")) return false;
        if (resources.getClass() == SimpleReloadableResourceManager.class) {
            resources = ((SimpleReloadableResourceManager) resources).domainResourceManagers.get(location.getNamespace());
            if (resources == null) return false;
        }
        if (resources.getClass() == FallbackResourceManager.class) {
            var packs = ((FallbackResourceManager) resources).resourcePacks;
            for (int i = packs.size() - 1; i >= 0; i--) {
                if (packs.get(i).resourceExists(location)) return true;
            }
            return false;
        }
        try (var resource = resources.getResource(location)) {
            return true;
        } catch (IOException missing) {
            return false;
        }
    }

    record Suffix(String value, boolean automatic) {
        void registerAliases() {
            CitResources.registerSpriteSuffix(value);
            if (automatic) CitResources.registerSpriteSuffix("_w");
        }

        boolean hasMask(IResourceManager resources, ResourceLocation location) {
            if (!hasTexture(resources, location)) return false;
            if (!automatic) return true;
            String path = location.getPath();
            String west = path.substring(0, path.length() - "_e.png".length()) + "_w.png";
            return !hasTexture(resources, new ResourceLocation(location.getNamespace(), west));
        }
    }

    public static String suffix() {
        return suffix == null ? null : suffix.value;
    }

    public static ResourceLocation spriteFile(String basePath, ResourceLocation sprite, String suffix) {
        return new ResourceLocation(sprite.getNamespace(), basePath + "/" + sprite.getPath() + suffix + ".png");
    }

    public static ResourceLocation standaloneLocation(ResourceLocation base) {
        String path = base.getPath();
        if (suffix == null || !path.endsWith(".png")) return null;
        return new ResourceLocation(base.getNamespace(), path.substring(0, path.length() - 4) + suffix.value + ".png");
    }

    static Suffix readSuffix(IResourceManager resources) {
        for (String path : new String[]{"optifine/emissive.properties", "mcpatcher/emissive.properties"}) {
            try (var resource = resources.getResource(new ResourceLocation("minecraft", path));
                    var stream = resource.getInputStream()) {
                Properties properties = new Properties();
                properties.load(stream);
                String suffix = properties.getProperty("suffix.emissive", "").trim();
                if (!suffix.contains("..") && suffix.matches("[a-z0-9_.-]+")) {
                    return new Suffix(suffix, false);
                }
            } catch (FileNotFoundException ignored) {
            } catch (IOException | IllegalArgumentException exception) {
                org.apache.logging.log4j.LogManager.getLogger("Voxtavium")
                        .warn("Failed to read emissive texture configuration {}", path, exception);
            }
        }
        return new Suffix("_e", true);
    }

    public static void register(TextureMap atlas, IResourceManager resources,
            Map<String, TextureAtlasSprite> registered, String basePath) {
        if (atlas != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        SPRITES.forEach((name, sprite) -> {
            ((SpriteExtension) atlas.getAtlasSprite(name)).celeritas$setEmissiveOverlay(null);
            ((SpriteExtension) sprite).celeritas$setEmissiveMask(false);
        });
        SPRITES.clear();
        QUADS.clear();
        for (var texture : STANDALONE.values()) texture.deleteGlTexture();
        STANDALONE.clear();
        standaloneGeneration++;
        terrainUsage = null;
        var mode = CeleritasVintage.options().advanced.emissiveTextureMode;
        suffix = mode.usesVanillaTextures() || mode.usesLabPbrTextures() ? readSuffix(resources) : null;
        if (suffix == null) return;
        suffix.registerAliases();
        if (!mode.usesVanillaTextures()) return;
        for (String name : new ArrayList<>(registered.keySet())) {
            ResourceLocation sprite = new ResourceLocation(name);
            ResourceLocation texture = spriteFile(basePath, sprite, suffix.value);
            if (!suffix.hasMask(resources, texture)) continue;
            ResourceLocation overlay = new ResourceLocation(sprite.getNamespace(), sprite.getPath() + suffix.value);
            TextureAtlasSprite mask = atlas.registerSprite(overlay);
            ((SpriteExtension) mask).celeritas$setEmissiveMask(true);
            SPRITES.put(name, mask);
        }
    }

    public static void finishRegistration(TextureMap atlas) {
        if (atlas != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        SPRITES.entrySet().removeIf(entry -> {
            TextureAtlasSprite base = atlas.getAtlasSprite(entry.getKey());
            TextureAtlasSprite sprite = entry.getValue();
            if (base == atlas.getMissingSprite() || atlas.getAtlasSprite(sprite.getIconName()) != sprite) return true;
            ((SpriteExtension) base).celeritas$setEmissiveOverlay(Overlay.create(base, sprite));
            if (terrainUsage == null) terrainUsage = new TerrainUsage();
            String name = entry.getKey();
            int path = name.indexOf(':') + 1;
            if (name.startsWith("blocks/", path) || name.startsWith("block/", path)
                    || name.startsWith("optifine/ctm/", path) || name.startsWith("mcpatcher/ctm/", path)) {
                terrainUsage.markUsed();
            }
            return false;
        });
    }

    public static void renderItem(RenderItem renderer, IBakedModel model, ItemStack stack) {
        if (stack.isEmpty() || SPRITES.isEmpty() || !CeleritasVintage.options().advanced.emissiveTextureMode.usesVanillaTextures()
                || CeleritasShadersApi.getInstance().isShaderPackInUse()) return;
        List<BakedQuad> overlays = new ArrayList<>();
        for (EnumFacing face : EnumFacing.VALUES) {
            collect(model.getQuads(null, face, 0L), overlays);
        }
        collect(model.getQuads(null, null, 0L), overlays);
        if (overlays.isEmpty()) return;
        drawFullbright(() -> {
            Tessellator tessellator = Tessellator.getInstance();
            BufferBuilder buffer = tessellator.getBuffer();
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.ITEM);
            renderer.renderQuads(buffer, overlays, -1, ItemStack.EMPTY);
            tessellator.draw();
        }, false, false);
    }

    private static boolean canRenderModels() {
        return suffix != null && CeleritasVintage.options().advanced.emissiveTextureMode.usesVanillaTextures()
                && !CeleritasShadersApi.getInstance().isShaderPackInUse()
                && !((MixinRenderManagerAccessor) Minecraft.getMinecraft().getRenderManager()).celeritas$isRenderingOutlines();
    }

    public static int modelOverlay() {
        return canRenderModels() ? boundModelOverlay() : 0;
    }

    private static int boundModelOverlay() {
        if (GlStateManager.activeTextureUnit != 0) return 0;
        int base = GlStateManager.textureState[0].textureName;
        if (!(TextureTracker.INSTANCE.getTexture(base) instanceof VintageSimpleTexture source)) return 0;
        return source.getEmissiveTexture(standaloneGeneration, EmissiveTextures::resolveStandalone);
    }

    public static boolean beginTileModel(int destroyStage) {
        return setRenderingTileModel(destroyStage < 0 && canRenderModels());
    }

    public static boolean setRenderingTileModel(boolean active) {
        boolean previous = renderingTileModel;
        renderingTileModel = active;
        return previous;
    }

    public static int tileModelOverlay() {
        if (!renderingTileModel || !GlStateManager.textureState[0].texture2DState.currentState
                || DisplayListState.isCompiling()) return 0;
        return boundModelOverlay();
    }

    public static boolean renderTileModelPart(int list) {
        int overlay = tileModelOverlay();
        if (overlay == 0) return false;

        GlStateManager.callList(list);
        drawModelOverlay(overlay, () -> GlStateManager.callList(list), true);
        return true;
    }

    private static int resolveStandalone(ResourceLocation base) {
        SimpleTexture overlay = STANDALONE.computeIfAbsent(base, EmissiveTextures::loadStandalone);
        return overlay == null ? 0 : overlay.getGlTextureId();
    }

    public static void renderModel(ModelBase model, Entity entity, float limbSwing, float swingAmount,
            float age, float yaw, float pitch, float scale) {
        int overlay = modelOverlay();
        if (overlay != 0) renderModelOverlay(overlay, model, entity, limbSwing, swingAmount, age, yaw, pitch, scale);
    }

    public static void renderModelOverlay(int overlay, ModelBase model, Entity entity, float limbSwing, float swingAmount,
            float age, float yaw, float pitch, float scale) {
        drawModelOverlay(overlay, () -> model.render(entity, limbSwing, swingAmount, age, yaw, pitch, scale), false);
    }

    public static void drawModelOverlay(int overlay, Runnable draw, boolean matchDepth) {
        int base = GlStateManager.textureState[0].textureName;
        try {
            GlStateManager.bindTexture(overlay);
            drawFullbright(draw, matchDepth,
                    CeleritasVintage.options().advanced.entityEmissiveMode == SodiumGameOptions.EntityEmissiveMode.DULL);
        } finally {
            GlStateManager.bindTexture(base);
        }
    }

    private static SimpleTexture loadStandalone(ResourceLocation base) {
        ResourceLocation location = standaloneLocation(base);
        if (location == null) return null;
        IResourceManager resources = Minecraft.getMinecraft().getResourceManager();
        if (!suffix.hasMask(resources, location)) return null;
        SimpleTexture texture = new SimpleTexture(location);
        int previousTexture = GlStateManager.textureState[0].textureName;
        try {
            texture.loadTexture(resources);
            return texture;
        } catch (FileNotFoundException ignored) {
        } catch (IOException | RuntimeException exception) {
            org.apache.logging.log4j.LogManager.getLogger("Voxtavium")
                    .warn("Failed to load emissive texture {}", location, exception);
        } finally {
            GlStateManager.bindTexture(previousTexture);
        }
        texture.deleteGlTexture();
        return null;
    }

    private static void drawFullbright(Runnable draw, boolean matchDepth, boolean directional) {
        boolean lighting = GlStateManager.lightingState.currentState;
        boolean blend = GlStateManager.blendState.blend.currentState;
        boolean depthMask = GlStateManager.depthState.maskEnabled;
        int depthFunc = GlStateManager.depthState.depthFunc;
        int srcRgb = GlStateManager.blendState.srcFactor;
        int dstRgb = GlStateManager.blendState.dstFactor;
        int srcAlpha = GlStateManager.blendState.srcFactorAlpha;
        int dstAlpha = GlStateManager.blendState.dstFactorAlpha;
        float lightX = OpenGlHelper.lastBrightnessX;
        float lightY = OpenGlHelper.lastBrightnessY;
        try {
            if (directional) GlStateManager.enableLighting(); else GlStateManager.disableLighting();
            GlStateManager.depthMask(false);
            if (matchDepth && depthMask) GlStateManager.depthFunc(GL11.GL_EQUAL);
            else if (depthFunc != GL11.GL_EQUAL) GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ZERO);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            draw.run();
        } finally {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightX, lightY);
            GlStateManager.depthMask(depthMask);
            GlStateManager.depthFunc(depthFunc);
            GlStateManager.tryBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blend) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
            if (lighting) GlStateManager.enableLighting(); else GlStateManager.disableLighting();
        }
    }

    private static void collect(List<BakedQuad> source, List<BakedQuad> target) {
        for (BakedQuad quad : source) {
            TextureAtlasSprite base = quad.getSprite();
            TextureAtlasSprite sprite = base == null ? null : SPRITES.get(base.getIconName());
            if (sprite == null || quad.getFormat() != DefaultVertexFormats.ITEM
                    || quad.getVertexData().length != 28) continue;
            BakedQuad overlay = QUADS.get(quad);
            if (overlay == null) {
                if (QUADS.size() >= 4096) QUADS.clear();
                int[] data = new BakedQuadRetextured(quad, sprite).getVertexData();
                for (int vertex = 0; vertex < 4; vertex++) data[vertex * 7 + 3] = -1;
                overlay = new BakedQuad(data, -1, quad.getFace(), sprite, false, DefaultVertexFormats.ITEM);
                QUADS.put(quad, overlay);
            }
            SpriteUtil.markSpriteActive(sprite);
            target.add(overlay);
        }
    }
}
