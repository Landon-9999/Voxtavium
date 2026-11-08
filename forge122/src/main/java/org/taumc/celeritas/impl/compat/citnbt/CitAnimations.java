package org.taumc.celeritas.impl.compat.citnbt;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

public final class CitAnimations {
    private static final Logger LOGGER = LogManager.getLogger("Voxtavium");
    private static final Animation[] EMPTY = new Animation[0];
    private static final UploadState UPLOAD_STATE = new UploadState();
    private static Animation[] animations = EMPTY;

    private CitAnimations() {
    }

    public static void clear() {
        for (Animation animation : animations) animation.close();
        animations = EMPTY;
    }

    public static void reload(IResourceManager manager, TextureManager textures) {
        clear();
        if (!CitRegistry.enabled() || textures == null) return;
        Set<ResourceLocation> targets = new HashSet<>();
        for (CitRule rule : CitRegistry.rules()) {
            if (rule.type == CitRule.Type.ITEM) continue;
            if (rule.texture != null) targets.add(CitArmorContext.texture(rule.texture));
            for (ResourceLocation texture : rule.textures.values()) targets.add(CitArmorContext.texture(texture));
        }
        if (targets.isEmpty()) return;
        List<ResourceLocation> configurations = new ArrayList<>();
        for (ResourceLocation entry : CitResources.entries()) {
            String path = entry.getPath();
            if ((path.startsWith("optifine/anim/") || path.startsWith("mcpatcher/anim/"))
                    && path.endsWith(".properties")) configurations.add(entry);
        }
        if (configurations.isEmpty()) return;
        configurations.sort(Comparator.comparing(ResourceLocation::toString));
        List<Animation> loaded = new ArrayList<>();
        UPLOAD_STATE.begin();
        try {
            for (ResourceLocation configuration : configurations) {
                Animation animation = null;
                try {
                    Properties properties = new Properties();
                    try (var resource = manager.getResource(configuration);
                            var stream = resource.getInputStream()) {
                        properties.load(stream);
                    }
                    ResourceLocation target = texture(configuration, required(properties, "to"));
                    if (!targets.contains(target)) continue;
                    animation = load(manager, configuration, properties, target);
                    ITextureObject object = textures.getTexture(target);
                    if (object == null) {
                        if (!textures.loadTexture(target, new SimpleTexture(target))) {
                            throw new IOException("Unable to load animation target " + target);
                        }
                        object = textures.getTexture(target);
                    }
                    if (object == TextureUtil.MISSING_TEXTURE) {
                        throw new IOException("Animation target is the missing texture: " + target);
                    }
                    animation.upload(object);
                    loaded.add(animation);
                    animation = null;
                } catch (IOException | RuntimeException exception) {
                    LOGGER.warn("Ignoring CIT texture animation {}: {}", configuration, exception.getMessage());
                } finally {
                    if (animation != null) animation.close();
                }
            }
            animations = loaded.toArray(EMPTY);
        } finally {
            UPLOAD_STATE.end();
        }
    }

    public static void invalidate(ResourceLocation target) {
        for (Animation animation : animations) {
            if (animation.target.equals(target)) animation.lastObject = null;
        }
    }

    public static void tick(TextureManager manager) {
        if (!CitRegistry.enabled() || animations.length == 0) return;
        boolean uploading = false;
        try {
            for (Animation animation : animations) {
                if (animation.failed) continue;
                boolean advanced = animation.frames.advance();
                ITextureObject target = manager.getTexture(animation.target);
                if (target == null || target == TextureUtil.MISSING_TEXTURE) continue;
                if (!advanced && target == animation.lastObject
                        && target.getGlTextureId() == animation.lastTexture) continue;
                if (!uploading) {
                    UPLOAD_STATE.begin();
                    uploading = true;
                }
                try {
                    animation.upload(target);
                } catch (RuntimeException exception) {
                    animation.failed = true;
                    LOGGER.warn("Disabling CIT texture animation {}: {}", animation.id, exception.getMessage());
                }
            }
        } finally {
            if (uploading) UPLOAD_STATE.end();
        }
    }

    private static Animation load(IResourceManager manager, ResourceLocation id, Properties properties,
            ResourceLocation target) throws IOException {
        ResourceLocation source = texture(id, required(properties, "from"));
        int x = integer(properties, "x", 0);
        int y = integer(properties, "y", 0);
        int width = integer(properties, "w", 1);
        int height = integer(properties, "h", 1);
        BufferedImage destination = image(manager, target);
        try {
            if ((long) x + width > destination.getWidth() || (long) y + height > destination.getHeight()) {
                throw new IllegalArgumentException("Animation rectangle exceeds target bounds: " + target);
            }
        } finally {
            destination.flush();
        }
        BufferedImage strip = image(manager, source);
        IntBuffer pixels = null;
        IntBuffer blended = null;
        try {
            if (strip.getWidth() != width || strip.getHeight() % height != 0) {
                throw new IllegalArgumentException("Source must be a vertical strip of " + width + 'x' + height + " tiles");
            }
            CitAnimationFrames frames = new CitAnimationFrames(properties, strip.getHeight() / height);
            int pixelCount = Math.multiplyExact(width, strip.getHeight());
            Math.multiplyExact(pixelCount, Integer.BYTES);
            pixels = MemoryUtil.memAllocInt(pixelCount);
            pixels.put(strip.getRGB(0, 0, width, strip.getHeight(), null, 0, width)).flip();
            if (frames.interpolates()) blended = MemoryUtil.memAllocInt(Math.multiplyExact(width, height));
            Animation animation = new Animation(id, target, x, y, width, height, frames, pixels, blended);
            pixels = null;
            blended = null;
            return animation;
        } finally {
            strip.flush();
            if (pixels != null) MemoryUtil.memFree(pixels);
            if (blended != null) MemoryUtil.memFree(blended);
        }
    }

    private static ResourceLocation texture(ResourceLocation id, String value) {
        return new ResourceLocation(CitPaths.resolveResource(id.toString(), value));
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("Missing " + key);
        return value.trim();
    }

    private static int integer(Properties properties, String key, int minimum) {
        try {
            int value = Integer.parseInt(required(properties, key));
            if (value >= minimum) return value;
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException(key + " must be an integer >= " + minimum);
    }

    private static BufferedImage image(IResourceManager manager, ResourceLocation id) throws IOException {
        try (var resource = manager.getResource(id); var stream = resource.getInputStream()) {
            BufferedImage image = ImageIO.read(stream);
            if (image == null) throw new IOException("Unsupported animation image: " + id);
            return image;
        }
    }

    private static final class Animation {
        private final ResourceLocation id;
        private final ResourceLocation target;
        private final int x;
        private final int y;
        private final int width;
        private final int height;
        private final int area;
        private final CitAnimationFrames frames;
        private final IntBuffer pixels;
        private final IntBuffer blended;
        private ITextureObject lastObject;
        private int lastTexture = -1;
        private boolean failed;

        private Animation(ResourceLocation id, ResourceLocation target, int x, int y, int width, int height,
                CitAnimationFrames frames, IntBuffer pixels, IntBuffer blended) {
            this.id = id;
            this.target = target;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
            this.area = Math.multiplyExact(width, height);
            this.frames = frames;
            this.pixels = pixels;
            this.blended = blended;
        }

        private void upload(ITextureObject object) {
            int texture = object.getGlTextureId();
            GlStateManager.bindTexture(texture);
            if (object != this.lastObject || texture != this.lastTexture) {
                int textureWidth = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
                int textureHeight = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
                if ((long) this.x + this.width > textureWidth || (long) this.y + this.height > textureHeight) {
                    throw new IllegalArgumentException("Animation rectangle exceeds loaded GL texture bounds: " + this.target);
                }
                this.lastObject = object;
                this.lastTexture = texture;
            }
            int offset = this.frames.tile() * this.area;
            IntBuffer data;
            if (this.blended != null && this.frames.elapsed() != 0 && this.frames.tile() != this.frames.nextTile()) {
                int next = this.frames.nextTile() * this.area;
                this.blended.clear();
                this.pixels.clear();
                for (int i = 0; i < this.area; i++) {
                    this.blended.put(CitAnimationFrames.mix(this.pixels.get(offset + i), this.pixels.get(next + i),
                            this.frames.elapsed(), this.frames.duration()));
                }
                this.blended.flip();
                data = this.blended;
            } else {
                this.pixels.clear();
                this.pixels.limit(offset + this.area).position(offset);
                data = this.pixels;
            }
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, this.x, this.y, this.width, this.height,
                    GL12.GL_BGRA, GL12.GL_UNSIGNED_INT_8_8_8_8_REV, data);
        }

        private void close() {
            MemoryUtil.memFree(this.pixels);
            if (this.blended != null) MemoryUtil.memFree(this.blended);
        }
    }

    private static final class UploadState {
        private int activeTexture;
        private int texture;
        private int alignment;
        private int rowLength;
        private int skipRows;
        private int skipPixels;
        private int swapBytes;
        private int lsbFirst;
        private boolean pixelBuffers;
        private int pixelBuffer;

        private void begin() {
            this.activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
            this.texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            this.alignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
            this.rowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
            this.skipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
            this.skipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
            this.swapBytes = GL11.glGetInteger(GL11.GL_UNPACK_SWAP_BYTES);
            this.lsbFirst = GL11.glGetInteger(GL11.GL_UNPACK_LSB_FIRST);
            var capabilities = GL.getCapabilities();
            this.pixelBuffers = capabilities.OpenGL21 || capabilities.GL_ARB_pixel_buffer_object;
            if (this.pixelBuffers) {
                this.pixelBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
                GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            }
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, Integer.BYTES);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, GL11.GL_FALSE);
            GL11.glPixelStorei(GL11.GL_UNPACK_LSB_FIRST, GL11.GL_FALSE);
        }

        private void end() {
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, this.alignment);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, this.rowLength);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, this.skipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, this.skipPixels);
            GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, this.swapBytes);
            GL11.glPixelStorei(GL11.GL_UNPACK_LSB_FIRST, this.lsbFirst);
            if (this.pixelBuffers) GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, this.pixelBuffer);
            GlStateManager.bindTexture(this.texture);
            GlStateManager.setActiveTexture(this.activeTexture);
        }
    }
}
