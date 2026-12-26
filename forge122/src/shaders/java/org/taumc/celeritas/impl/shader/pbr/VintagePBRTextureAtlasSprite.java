/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.impl.shader.pbr;

import net.irisshaders.iris.texture.format.TextureFormat;
import net.irisshaders.iris.texture.format.TextureFormatLoader;
import net.irisshaders.iris.texture.mipmap.ChannelMipmapGenerator;
import net.irisshaders.iris.texture.mipmap.CustomMipmapGenerator;
import net.irisshaders.iris.texture.mipmap.LinearBlendFunction;
import net.irisshaders.iris.texture.pbr.PBRType;
import net.minecraft.client.renderer.texture.PngSizeInfo;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.util.ResourceLocation;
import org.embeddedt.embeddium.compat.mc.MCNativeImage;
import org.taumc.celeritas.mixin.shaders.texture.MixinTextureAtlasSpritePBRAccessor;
import org.taumc.celeritas.impl.shaders.EmissiveTextureMask;
import org.taumc.celeritas.impl.render.terrain.SpriteMipmaps;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.embeddedt.embeddium.compat.mc.MinecraftVersionShimService.MINECRAFT_SHIM;

public final class VintagePBRTextureAtlasSprite extends TextureAtlasSprite {
    private static final CustomMipmapGenerator LINEAR_MIPMAP_GENERATOR = new ChannelMipmapGenerator(
            LinearBlendFunction.INSTANCE,
            LinearBlendFunction.INSTANCE,
            LinearBlendFunction.INSTANCE,
            LinearBlendFunction.INSTANCE);

    private final TextureAtlasSprite baseSprite;
    private int lastBaseFrame;
    private int lastBaseTick;

    private VintagePBRTextureAtlasSprite(ResourceLocation location, TextureAtlasSprite baseSprite) {
        super(location.toString());
        this.baseSprite = baseSprite;
    }

    public static VintagePBRTextureAtlasSprite load(IResourceManager resourceManager, ResourceLocation location,
            TextureAtlasSprite baseSprite, PBRType type, int atlasWidth, int atlasHeight, int mipmapLevels)
            throws IOException {
        return load(resourceManager, location, baseSprite, type, atlasWidth, atlasHeight, mipmapLevels, false);
    }

    public static VintagePBRTextureAtlasSprite load(IResourceManager resourceManager, ResourceLocation location,
            TextureAtlasSprite baseSprite, PBRType type, int atlasWidth, int atlasHeight, int mipmapLevels,
            boolean emissive) throws IOException {
        VintagePBRTextureAtlasSprite sprite = new VintagePBRTextureAtlasSprite(location, baseSprite);
        int shortestSide = Math.min(baseSprite.getIconWidth(), baseSprite.getIconHeight());
        mipmapLevels = Math.min(mipmapLevels, Integer.SIZE - 1 - Integer.numberOfLeadingZeros(shortestSide));
        PngSizeInfo size;

        try (IResource resource = resourceManager.getResource(location)) {
            size = PngSizeInfo.makeFromResource(resource);
        }

        try (IResource resource = resourceManager.getResource(location)) {
            AnimationMetadataSection animation = resource.getMetadata("animation");
            IResource spriteResource = resource;
            if (animation == null && shouldInheritAnimation(size, baseSprite)) {
                animation = ((MixinTextureAtlasSpritePBRAccessor) baseSprite).celeritas$getAnimationMetadata();
                spriteResource = new InheritedAnimationResource(resource, animation);
            }
            sprite.loadSprite(size, animation != null);
            sprite.loadSpriteFrames(spriteResource, mipmapLevels + 1);
        }

        sprite.resizeFrames(baseSprite.getIconWidth(), baseSprite.getIconHeight());
        if (emissive) {
            for (int[][] frame : sprite.framesTextureData) {
                if (frame != null) {
                    EmissiveTextureMask.convertToLabPbr(frame[0]);
                    SpriteMipmaps.generateLabPbrEmission(frame, sprite.width, mipmapLevels);
                }
            }
        } else {
            sprite.generatePBRMipmaps(mipmapLevels, type);
        }
        sprite.initSprite(atlasWidth, atlasHeight, baseSprite.getOriginX(), baseSprite.getOriginY(), false);
        sprite.synchronizeAnimation();
        return sprite;
    }

    private static boolean shouldInheritAnimation(PngSizeInfo size, TextureAtlasSprite baseSprite) {
        return baseSprite.hasAnimationMetadata()
                && size.pngHeight > size.pngWidth
                && size.pngHeight % size.pngWidth == 0
                && size.pngHeight / size.pngWidth == baseSprite.getFrameCount();
    }

    public boolean shouldAdvanceAnimation() {
        if (!this.hasAnimationMetadata()) {
            return false;
        }
        if (!this.baseSprite.hasAnimationMetadata()) {
            return true;
        }

        MixinTextureAtlasSpritePBRAccessor base = (MixinTextureAtlasSpritePBRAccessor) this.baseSprite;
        return base.celeritas$getFrameCounter() != this.lastBaseFrame
                || base.celeritas$getTickCounter() != this.lastBaseTick;
    }

    public void advanceAnimation() {
        if (this.baseSprite.hasAnimationMetadata()) {
            MixinTextureAtlasSpritePBRAccessor base = (MixinTextureAtlasSpritePBRAccessor) this.baseSprite;
            this.lastBaseFrame = base.celeritas$getFrameCounter();
            this.lastBaseTick = base.celeritas$getTickCounter();
        }
        this.updateAnimation();
    }

    public void uploadCurrentFrame() {
        MixinTextureAtlasSpritePBRAccessor accessor = (MixinTextureAtlasSpritePBRAccessor) (Object) this;
        AnimationMetadataSection metadata = accessor.celeritas$getAnimationMetadata();
        int frame = metadata == null ? 0 : metadata.getFrameIndex(accessor.celeritas$getFrameCounter());
        if (frame >= 0 && frame < this.getFrameCount() && this.getFrameTextureData(frame) != null) {
            TextureUtil.uploadTextureMipmap(this.getFrameTextureData(frame), this.getIconWidth(), this.getIconHeight(),
                    this.getOriginX(), this.getOriginY(), false, false);
        }
    }

    private void synchronizeAnimation() {
        MixinTextureAtlasSpritePBRAccessor base = (MixinTextureAtlasSpritePBRAccessor) this.baseSprite;
        this.lastBaseFrame = base.celeritas$getFrameCounter();
        this.lastBaseTick = base.celeritas$getTickCounter();

        AnimationMetadataSection baseMetadata = base.celeritas$getAnimationMetadata();
        MixinTextureAtlasSpritePBRAccessor target = (MixinTextureAtlasSpritePBRAccessor) (Object) this;
        AnimationMetadataSection targetMetadata = target.celeritas$getAnimationMetadata();
        if (baseMetadata == null || targetMetadata == null) {
            return;
        }

        int elapsed = this.lastBaseTick;
        for (int frame = 0; frame < this.lastBaseFrame; frame++) {
            elapsed += Math.max(1, baseMetadata.getFrameTimeSingle(frame));
        }

        int targetFrames = targetMetadata.getFrameCount() == 0
                ? this.getFrameCount()
                : targetMetadata.getFrameCount();
        int cycle = 0;
        for (int frame = 0; frame < targetFrames; frame++) {
            cycle += Math.max(1, targetMetadata.getFrameTimeSingle(frame));
        }
        if (cycle == 0) {
            return;
        }

        elapsed %= cycle;
        int targetFrame = 0;
        while (targetFrame + 1 < targetFrames) {
            int frameTime = Math.max(1, targetMetadata.getFrameTimeSingle(targetFrame));
            if (elapsed < frameTime) {
                break;
            }
            elapsed -= frameTime;
            targetFrame++;
        }

        target.celeritas$setFrameCounter(targetFrame);
        target.celeritas$setTickCounter(elapsed);
    }

    private void resizeFrames(int targetWidth, int targetHeight) {
        int sourceWidth = this.width;
        int sourceHeight = this.height;
        if (sourceWidth == targetWidth && sourceHeight == targetHeight) {
            return;
        }

        List<int[][]> resizedFrames = new ArrayList<>(this.framesTextureData.size());
        for (int[][] frame : this.framesTextureData) {
            if (frame == null) {
                resizedFrames.add(null);
                continue;
            }

            int[][] resized = new int[frame.length][];
            resized[0] = scale(frame[0], sourceWidth, sourceHeight, targetWidth, targetHeight);
            resizedFrames.add(resized);
        }

        this.framesTextureData = resizedFrames;
        this.width = targetWidth;
        this.height = targetHeight;
    }

    private void generatePBRMipmaps(int mipmapLevels, PBRType type) {
        TextureFormat format = TextureFormatLoader.getFormat();
        CustomMipmapGenerator generator = format == null ? null : format.getMipmapGenerator(type);
        if (generator == null) {
            generator = LINEAR_MIPMAP_GENERATOR;
        }

        List<int[][]> mipmappedFrames = new ArrayList<>(this.framesTextureData.size());
        for (int[][] frame : this.framesTextureData) {
            if (frame == null) {
                mipmappedFrames.add(null);
                continue;
            }

            MCNativeImage image = MINECRAFT_SHIM.createNativeImage(this.width, this.height, false);
            for (int y = 0; y < this.height; y++) {
                for (int x = 0; x < this.width; x++) {
                    image.setPixelRGBA(x, y, argbToAbgr(frame[0][y * this.width + x]));
                }
            }

            MCNativeImage[] images = generator.generateMipLevels(new MCNativeImage[] {image}, mipmapLevels);
            int[][] levels = new int[images.length][];
            for (int level = 0; level < images.length; level++) {
                MCNativeImage mip = images[level];
                levels[level] = new int[mip.getWidth() * mip.getHeight()];
                for (int y = 0; y < mip.getHeight(); y++) {
                    for (int x = 0; x < mip.getWidth(); x++) {
                        levels[level][y * mip.getWidth() + x] = abgrToArgb(mip.getPixelRGBA(x, y));
                    }
                }
            }
            mipmappedFrames.add(levels);
        }

        this.framesTextureData = mipmappedFrames;
    }

    private static int[] scale(int[] pixels, int sourceWidth, int sourceHeight, int targetWidth, int targetHeight) {
        BufferedImage source = new BufferedImage(sourceWidth, sourceHeight, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(0, 0, sourceWidth, sourceHeight, pixels, 0, sourceWidth);
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = target.createGraphics();
        Object interpolation = targetWidth % sourceWidth == 0 && targetHeight % sourceHeight == 0
                ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                : RenderingHints.VALUE_INTERPOLATION_BILINEAR;
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
        graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        graphics.dispose();
        return target.getRGB(0, 0, targetWidth, targetHeight, null, 0, targetWidth);
    }

    private static int argbToAbgr(int color) {
        return color & 0xFF00FF00 | color << 16 & 0x00FF0000 | color >>> 16 & 0x000000FF;
    }

    private static int abgrToArgb(int color) {
        return argbToAbgr(color);
    }

    private static final class InheritedAnimationResource implements IResource {
        private final IResource delegate;
        private final AnimationMetadataSection animation;

        private InheritedAnimationResource(IResource delegate, AnimationMetadataSection animation) {
            this.delegate = delegate;
            this.animation = animation;
        }

        @Override
        public ResourceLocation getResourceLocation() {
            return this.delegate.getResourceLocation();
        }

        @Override
        public InputStream getInputStream() {
            return this.delegate.getInputStream();
        }

        @Override
        public boolean hasMetadata() {
            return true;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T extends IMetadataSection> T getMetadata(String sectionName) {
            return "animation".equals(sectionName) ? (T) this.animation : this.delegate.getMetadata(sectionName);
        }

        @Override
        public String getResourcePackName() {
            return this.delegate.getResourcePackName();
        }

        @Override
        public void close() throws IOException {
            this.delegate.close();
        }
    }
}
