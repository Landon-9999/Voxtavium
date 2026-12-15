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

import java.io.IOException;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class ShaderWaterSprite extends TextureAtlasSprite {
    private static final int WATER_TINT = 0xFF3F76E4;
    private static final int NEUTRAL = 178;
    private static final int AVERAGE_RGB = ColorMixer.mul(WATER_TINT, NEUTRAL * 0x010101);
    private static final List<String> NAMES = List.of("water_still", "water_flow", "water_overlay");
    private static volatile Map<TextureAtlasSprite, ShaderWaterSprite> sprites = Map.of();
    private final ResourceLocation source;

    private ShaderWaterSprite(String name) {
        super("celeritas:blocks/" + name);
        this.source = new ResourceLocation("minecraft", "blocks/" + name);
    }

    public static void register(TextureMap atlas, IResourceManager resources) {
        if (atlas != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        for (String name : NAMES) {
            ResourceLocation file = new ResourceLocation("minecraft", atlas.getBasePath() + "/blocks/" + name + ".png");
            try (var resource = resources.getResource(file)) {
                if (!"Default".equals(resource.getResourcePackName())) return;
            } catch (IOException e) {
                return;
            }
        }
        for (String name : NAMES) atlas.setTextureEntry(new ShaderWaterSprite(name));
    }

    public static void finishRegistration(TextureMap atlas) {
        if (atlas != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        var loaded = new IdentityHashMap<TextureAtlasSprite, ShaderWaterSprite>(NAMES.size());
        for (String name : NAMES) {
            if (!(atlas.getAtlasSprite("celeritas:blocks/" + name) instanceof ShaderWaterSprite sprite)) {
                sprites = Map.of();
                return;
            }
            loaded.put(atlas.getAtlasSprite(sprite.source.toString()), sprite);
        }
        sprites = loaded;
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
        this.width = original.getIconWidth();
        this.height = original.getIconHeight();
        var animation = ((MixinTextureAtlasSpritePBRAccessor) original).celeritas$getAnimationMetadata();
        ((MixinTextureAtlasSpritePBRAccessor) (Object) this).celeritas$setAnimationMetadata(animation);
        int green = 0;
        for (int i = 0; i < original.getFrameCount(); i++) {
            int[][] frame = original.getFrameTextureData(i);
            for (int pixel : frame[0]) green += ColorARGB.unpackGreen(pixel);
            int[][] copy = new int[frame.length][];
            copy[0] = frame[0].clone();
            this.framesTextureData.add(copy);
        }
        int offset = NEUTRAL - Math.round((float) green / (this.width * this.height * original.getFrameCount()));
        for (int[][] frame : this.framesTextureData) {
            int[] pixels = frame[0];
            for (int i = 0; i < pixels.length; i++) {
                int gray = Math.clamp(ColorARGB.unpackGreen(pixels[i]) + offset, 0, 255);
                pixels[i] = (pixels[i] & 0xFF000000) | gray * 0x010101;
            }
        }
        return false;
    }

    public static int distantBase(int color) {
        return sprites.isEmpty() ? color : (color & 0xFF000000) | AVERAGE_RGB;
    }

    public static TextureAtlasSprite remap(TextureAtlasSprite source, ChunkVertexEncoder.Vertex[] quad) {
        ShaderWaterSprite target = sprites.get(source);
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
