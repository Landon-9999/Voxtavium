package org.taumc.celeritas.impl.shaders;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.embeddedt.embeddium.api.util.ColorARGB;
import org.embeddedt.embeddium.api.util.ColorMixer;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.taumc.celeritas.mixin.shaders.texture.MixinTextureAtlasSpritePBRAccessor;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class ShaderWaterSprite extends TextureAtlasSprite {
    private static final int WATER_TINT = 0xFF3F76E4;
    private static final int NEUTRAL = 178;
    private static final int AVERAGE_RGB = ColorMixer.mul(WATER_TINT, NEUTRAL * 0x010101);
    private static final int LEGACY_WATER_RGB = 0x2F43F4;
    private static final int PALETTE_TOLERANCE = 24;
    private static final String STILL = "water_still";
    private static final List<String> NAMES = List.of(STILL, "water_flow", "water_overlay");
    private record WaterSprites(Map<TextureAtlasSprite, ShaderWaterSprite> remaps, boolean hasStill) {}
    private static volatile WaterSprites sprites = new WaterSprites(Map.of(), false);
    private final ResourceLocation source;

    private ShaderWaterSprite(String name) {
        super("celeritas:blocks/" + name);
        this.source = new ResourceLocation("minecraft", "blocks/" + name);
    }

    public static void register(TextureMap atlas) {
        if (atlas != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        for (String name : NAMES) atlas.setTextureEntry(new ShaderWaterSprite(name));
    }

    public static void finishRegistration(TextureMap atlas) {
        if (atlas != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        var loaded = new IdentityHashMap<TextureAtlasSprite, ShaderWaterSprite>(NAMES.size());
        boolean hasStill = false;
        for (String name : NAMES) {
            if (atlas.getAtlasSprite("celeritas:blocks/" + name) instanceof ShaderWaterSprite sprite) {
                loaded.put(atlas.getAtlasSprite(sprite.source.toString()), sprite);
                if (STILL.equals(name)) hasStill = true;
            }
        }
        sprites = new WaterSprites(loaded, hasStill);
    }

    @Override
    public Collection<ResourceLocation> getDependencies() {
        return List.of(this.source);
    }

    @Override
    public boolean hasCustomLoader(IResourceManager resources, ResourceLocation location) {
        return true;
    }

    @Override
    public boolean load(IResourceManager resources, ResourceLocation location, Function<ResourceLocation, TextureAtlasSprite> lookup) {
        TextureAtlasSprite original = lookup.apply(this.source);
        if (original.getClass() != TextureAtlasSprite.class || original.getFrameCount() == 0) return true;
        int green = legacyWaterBrightness(original);
        if (green < 0) return true;

        this.width = original.getIconWidth();
        this.height = original.getIconHeight();
        var animation = ((MixinTextureAtlasSpritePBRAccessor) original).celeritas$getAnimationMetadata();
        ((MixinTextureAtlasSpritePBRAccessor) (Object) this).celeritas$setAnimationMetadata(animation);
        int offset = NEUTRAL - green;
        for (int i = 0; i < original.getFrameCount(); i++) {
            int[][] frame = original.getFrameTextureData(i);
            int[][] copy = new int[frame.length][];
            int[] pixels = frame[0];
            copy[0] = new int[pixels.length];
            for (int j = 0; j < pixels.length; j++) {
                int gray = Math.clamp(ColorARGB.unpackGreen(pixels[j]) + offset, 0, 255);
                copy[0][j] = (pixels[j] & 0xFF000000) | gray * 0x010101;
            }
            this.framesTextureData.add(copy);
        }
        return false;
    }

    private static int legacyWaterBrightness(TextureAtlasSprite original) {
        long red = 0, green = 0, blue = 0, count = 0;
        for (int i = 0; i < original.getFrameCount(); i++) {
            int[][] frame = original.getFrameTextureData(i);
            if (frame == null || frame[0] == null) return -1;
            for (int pixel : frame[0]) {
                if (ColorARGB.unpackAlpha(pixel) == 0) continue;
                red += ColorARGB.unpackRed(pixel);
                green += ColorARGB.unpackGreen(pixel);
                blue += ColorARGB.unpackBlue(pixel);
                count++;
            }
        }
        if (count == 0
                || Math.abs(red - count * ColorARGB.unpackRed(LEGACY_WATER_RGB)) > count * PALETTE_TOLERANCE
                || Math.abs(green - count * ColorARGB.unpackGreen(LEGACY_WATER_RGB)) > count * PALETTE_TOLERANCE
                || Math.abs(blue - count * ColorARGB.unpackBlue(LEGACY_WATER_RGB)) > count * PALETTE_TOLERANCE) {
            return -1;
        }
        return Math.round((float) green / count);
    }

    public static int distantBase(int color) {
        return sprites.hasStill ? (color & 0xFF000000) | AVERAGE_RGB : color;
    }

    public static TextureAtlasSprite remap(TextureAtlasSprite source, ChunkVertexEncoder.Vertex[] quad) {
        ShaderWaterSprite target = sprites.remaps.get(source);
        if (target == null) return source;
        float du = target.getMinU() - source.getMinU();
        float dv = target.getMinV() - source.getMinV();
        for (var vertex : quad) {
            vertex.u += du;
            vertex.v += dv;
            vertex.color = ColorMixer.mul(vertex.color, ColorARGB.toABGR(WATER_TINT));
        }
        return target;
    }
}
