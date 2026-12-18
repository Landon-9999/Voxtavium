package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BakedQuadRetextured;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.compat.citnbt.CitResources;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.render.terrain.sprite.SpriteUtil;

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

    public static String readSuffix(IResourceManager resources) {
        for (String path : new String[]{"optifine/emissive.properties", "mcpatcher/emissive.properties"}) {
            try (var resource = resources.getResource(new ResourceLocation("minecraft", path));
                    var stream = resource.getInputStream()) {
                Properties properties = new Properties();
                properties.load(stream);
                String suffix = properties.getProperty("suffix.emissive", "").trim();
                if (!suffix.isEmpty() && suffix.matches("[a-z0-9_.-]+")) {
                    return suffix;
                }
            } catch (FileNotFoundException ignored) {
            } catch (IOException exception) {
                org.apache.logging.log4j.LogManager.getLogger("Voxtavium")
                        .warn("Failed to read emissive texture configuration {}", path, exception);
            }
        }
        return null;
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
        terrainUsage = null;
        var mode = CeleritasVintage.options().advanced.emissiveTextureMode;
        if (!mode.usesVanillaTextures() && !mode.usesLabPbrTextures()) return;
        String suffix = readSuffix(resources);
        if (suffix == null) return;
        CitResources.registerEmissiveAliases(suffix);
        if (!mode.usesVanillaTextures()) return;
        for (String name : new ArrayList<>(registered.keySet())) {
            ResourceLocation sprite = new ResourceLocation(name);
            ResourceLocation overlay = new ResourceLocation(sprite.getNamespace(), sprite.getPath() + suffix);
            ResourceLocation texture = new ResourceLocation(sprite.getNamespace(),
                    basePath + "/" + overlay.getPath() + ".png");
            try (var resource = resources.getResource(texture)) {
                TextureAtlasSprite mask = atlas.registerSprite(overlay);
                ((SpriteExtension) mask).celeritas$setEmissiveMask(true);
                SPRITES.put(name, mask);
            } catch (FileNotFoundException ignored) {
            } catch (IOException exception) {
                org.apache.logging.log4j.LogManager.getLogger("Voxtavium")
                        .warn("Failed to read emissive texture {}", texture, exception);
            }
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
            GlStateManager.disableLighting();
            GlStateManager.depthMask(false);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ZERO);
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
            Tessellator tessellator = Tessellator.getInstance();
            BufferBuilder buffer = tessellator.getBuffer();
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.ITEM);
            renderer.renderQuads(buffer, overlays, -1, ItemStack.EMPTY);
            tessellator.draw();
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
