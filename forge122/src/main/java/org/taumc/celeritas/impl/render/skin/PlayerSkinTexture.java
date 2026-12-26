package org.taumc.celeritas.impl.render.skin;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.texture.TextureTracker;
import net.irisshaders.iris.texture.pbr.PBRTextureManager;
import net.irisshaders.iris.texture.pbr.loader.PBRTextureLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ThreadDownloadImageData;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.init.MobEffects;
import org.embeddedt.embeddium.compat.mc.MCAbstractTexture;
import org.embeddedt.embeddium.compat.mc.MCResourceManager;
import org.embeddedt.embeddium.impl.resource.VintageAbstractTexture;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;
import org.taumc.celeritas.impl.shaders.EmissiveTextureMask;
import org.taumc.celeritas.mixin.shaders.accessor.MixinRenderManagerAccessor;

import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.DataBufferInt;
import java.awt.image.Raster;

public final class PlayerSkinTexture extends VintageAbstractTexture {
    public static final class Image extends BufferedImage {
        private static final int[] ARGB = {0xff0000, 0xff00, 0xff, 0xff000000};
        private final SkinFeatures features;

        public Image(SkinFeatures features) {
            super(ColorModel.getRGBdefault(), Raster.createPackedRaster(
                    new DataBufferInt(features.open().pixels(), 64 * 64), 64, 64, 64, ARGB, null), false, null);
            this.features = features;
        }
    }

    private static final BlinkTiming TIMING = new BlinkTiming(80, 4);
    private final SkinFeatures features;
    private final SkinFeatures.Frame frame;
    private final int id;
    private PlayerSkinTexture nextVariant;
    private SkinGlint glint;
    private int overlay;

    public PlayerSkinTexture(ThreadDownloadImageData source, Image image, int id) {
        this(source, image.features, image.features.open(), id);
    }

    private PlayerSkinTexture(ITextureObject source, SkinFeatures features, SkinFeatures.Frame frame, int id) {
        super(source);
        this.features = features;
        this.frame = frame;
        this.id = id;
        PBRTextureManager.INSTANCE.onDeleteTexture(id);
        TextureTracker.INSTANCE.trackTexture(id, this);
    }

    @Override
    public int getId() {
        return id;
    }

    public boolean matches(BufferedImage image) {
        return image instanceof Image skin && features == skin.features;
    }

    public static void selectFrame(AbstractClientPlayer player) {
        PlayerSkinTexture skin = bound();
        if (skin == null) return;
        SkinFeatures.Frame target = skin.features.open();
        if (skin.features.closed() != null && Minecraft.getMinecraft().world != null) {
            int index = TIMING.frame(BlinkTiming.seed(player.getUniqueID()), player.ticksExisted,
                    player.isPlayerSleeping(), player.isPotionActive(MobEffects.BLINDNESS), skin.features.half() != null);
            if (index == 1) target = skin.features.closed();
            if (index == 2) target = skin.features.half();
        }
        skin.select(player, target);
    }

    public static void selectArm(AbstractClientPlayer player) {
        PlayerSkinTexture skin = bound();
        if (skin != null) skin.select(player, skin.frame);
    }

    private void select(AbstractClientPlayer player, SkinFeatures.Frame target) {
        if (target.slim() != null && "slim".equals(player.getSkinType())) target = target.slim();
        if (frame == target) return;
        PlayerSkinTexture next = nextVariant;
        while (next != null && next.frame != target) next = next.nextVariant;
        if (next == null) {
            next = new PlayerSkinTexture(getTexture(), features, target, upload(target.pixels()));
            next.nextVariant = nextVariant;
            nextVariant = next;
        }
        next.bind();
        if (CeleritasVintage.options().advanced.useShaderEntityMaterialIsolation) {
            var pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
            if (pipeline != null) pipeline.onSetShaderTexture(next.id);
        }
    }

    private static int upload(int[] pixels) {
        int previous = GlStateManager.textureState[0].textureName;
        int texture = TextureUtil.glGenTextures();
        try {
            TextureUtil.allocateTexture(texture, 64, 64);
            TextureUtil.uploadTexture(texture, pixels, 64, 64);
            return texture;
        } catch (RuntimeException | Error e) {
            TextureUtil.deleteTexture(texture);
            throw e;
        } finally {
            GlStateManager.bindTexture(previous);
        }
    }

    private static PlayerSkinTexture bound() {
        if (GlStateManager.activeTextureUnit != 0) return null;
        int id = GlStateManager.textureState[0].textureName;
        return TextureTracker.INSTANCE.getTexture(id) instanceof PlayerSkinTexture skin ? skin : null;
    }

    public static PlayerSkinTexture boundOverlay() {
        PlayerSkinTexture skin = bound();
        if (skin == null) return null;
        if (skin.frame.glint() == null && !skin.drawEmission()) return null;
        if (CeleritasShadersApi.getInstance().isRenderingShadowPass()
                || ((MixinRenderManagerAccessor) Minecraft.getMinecraft().getRenderManager()).celeritas$isRenderingOutlines()) return null;
        return skin;
    }

    private boolean drawEmission() {
        return frame.emissive() != null && CeleritasVintage.options().advanced.emissiveTextureMode.usesVanillaTextures()
                && !CeleritasShadersApi.getInstance().isShaderPackInUse();
    }

    public void renderOverlay(Runnable draw) {
        if (drawEmission()) {
            if (overlay == 0) overlay = upload(frame.emissive());
            EmissiveTextures.drawModelOverlay(overlay, draw, true);
        }
        if (frame.glint() != null) {
            if (glint == null) glint = new SkinGlint();
            glint.render(frame.glint(), draw);
        }
    }

    public void loadMaterial(MCResourceManager resources, PBRTextureLoader.PBRTextureConsumer consumer) {
        var options = CeleritasVintage.options().advanced;
        if (!options.useShaderEntityPbrTextures || !options.emissiveTextureMode.usesLabPbrTextures()) return;
        if (frame.emissive() == null) return;
        int previous = GlStateManager.textureState[GlStateManager.activeTextureUnit].textureName;
        SpecularMask specular = null;
        try {
            specular = new SpecularMask();
            specular.upload(frame.emissive());
            consumer.acceptSpecularTexture(specular);
        } catch (RuntimeException | Error e) {
            if (specular != null) specular.close();
            throw e;
        } finally {
            GlStateManager.bindTexture(previous);
        }
    }

    public void reloadMaterial() {
        for (PlayerSkinTexture skin = this; skin != null; skin = skin.nextVariant) {
            PBRTextureManager.INSTANCE.onDeleteTexture(skin.id);
        }
    }

    private void deleteFrame() {
        close();
        TextureTracker.INSTANCE.onDeleteTexture(id);
        PBRTextureManager.INSTANCE.onDeleteTexture(id);
        TextureUtil.deleteTexture(id);
    }

    @Override
    public void close() {
        if (nextVariant != null) {
            nextVariant.deleteFrame();
            nextVariant = null;
        }
        if (overlay != 0) {
            TextureUtil.deleteTexture(overlay);
            overlay = 0;
        }
        if (glint != null) glint.release();
    }

    private static final class SpecularMask extends DynamicTexture implements MCAbstractTexture {
        SpecularMask() {
            super(64, 64);
        }

        void upload(int[] mask) {
            int[] pixels = getTextureData();
            System.arraycopy(mask, 0, pixels, 0, pixels.length);
            EmissiveTextureMask.convertToLabPbr(pixels);
            updateDynamicTexture();
        }

        @Override
        public int getId() {
            return getGlTextureId();
        }

        @Override
        public void bind() {
            GlStateManager.bindTexture(getId());
        }

        @Override
        public void releaseId() {
            deleteGlTexture();
        }

        @Override
        public void close() {
            releaseId();
        }
    }
}
