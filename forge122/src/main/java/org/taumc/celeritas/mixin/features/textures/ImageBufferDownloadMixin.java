package org.taumc.celeritas.mixin.features.textures;

import net.minecraft.client.renderer.ImageBufferDownload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.render.skin.PlayerSkinTexture;
import org.taumc.celeritas.impl.render.skin.SkinFeatures;

import java.awt.image.BufferedImage;

@Mixin(ImageBufferDownload.class)
public abstract class ImageBufferDownloadMixin {
    @Inject(method = "parseUserSkin", at = @At("HEAD"), cancellable = true)
    private void celeritas$parseSkin(BufferedImage raw, CallbackInfoReturnable<BufferedImage> cir) {
        SkinFeatures features = SkinFeatures.decode(raw);
        if (features != null) cir.setReturnValue(new PlayerSkinTexture.Image(features));
    }
}
