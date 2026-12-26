package org.taumc.celeritas.mixin.features.textures;

import net.minecraft.client.renderer.ThreadDownloadImageData;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.skin.PlayerSkinTexture;

import java.awt.image.BufferedImage;

@Mixin(ThreadDownloadImageData.class)
public abstract class ThreadDownloadImageDataMixin extends SimpleTexture {
    @Shadow private BufferedImage bufferedImage;
    @Shadow private boolean textureUploaded;
    @Unique private PlayerSkinTexture celeritas$skin;

    protected ThreadDownloadImageDataMixin(ResourceLocation location) {
        super(location);
    }

    @Inject(method = "loadTexture", at = @At("HEAD"))
    private void celeritas$reloadSkinMaterial(IResourceManager resources, CallbackInfo ci) {
        if (celeritas$skin != null && glTextureId >= 0) celeritas$skin.reloadMaterial();
    }

    @Inject(method = "checkTextureUploaded", at = @At("HEAD"))
    private void celeritas$checkSkin(CallbackInfo ci) {
        if (!textureUploaded) return;
        if (celeritas$skin != null) {
            if (glTextureId >= 0 && celeritas$skin.matches(bufferedImage)) return;
            deleteGlTexture();
            celeritas$skin = null;
            textureUploaded = false;
        } else if (bufferedImage instanceof PlayerSkinTexture.Image) {
            textureUploaded = false;
        }
    }

    @Inject(method = "checkTextureUploaded", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/TextureUtil;uploadTextureImage(ILjava/awt/image/BufferedImage;)I",
            shift = At.Shift.AFTER))
    private void celeritas$trackSkin(CallbackInfo ci) {
        if (bufferedImage instanceof PlayerSkinTexture.Image image) {
            celeritas$skin = new PlayerSkinTexture((ThreadDownloadImageData) (Object) this, image, glTextureId);
        }
    }
}
