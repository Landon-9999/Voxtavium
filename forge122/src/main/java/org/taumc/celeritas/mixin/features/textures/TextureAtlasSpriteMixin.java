package org.taumc.celeritas.mixin.features.textures;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.EmissiveMipmaps;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

@Mixin(TextureAtlasSprite.class)
public abstract class TextureAtlasSpriteMixin implements SpriteExtension {
    private boolean celeritas$isActive = false;
    private EmissiveTextures.Overlay celeritas$emissiveOverlay;
    private boolean celeritas$emissiveMask;

    @Override
    public void celeritas$setEmissiveMask(boolean emissive) {
        this.celeritas$emissiveMask = emissive;
    }

    @Inject(method = "generateMipmaps", at = @At("HEAD"))
    private void celeritas$prepareEmissiveMipmaps(int levels, CallbackInfo ci) {
        if (!this.celeritas$emissiveMask || levels == 0) return;
        TextureAtlasSprite sprite = (TextureAtlasSprite) (Object) this;
        for (int i = 0; i < sprite.getFrameCount(); i++) {
            int[][] frame = sprite.getFrameTextureData(i);
            if (frame != null) EmissiveMipmaps.generate(frame, sprite.getIconWidth(), levels, false);
        }
    }

    @Override
    public void celeritas$setEmissiveOverlay(EmissiveTextures.Overlay overlay) {
        this.celeritas$emissiveOverlay = overlay;
    }

    @Override
    public EmissiveTextures.Overlay celeritas$getEmissiveOverlay() {
        return this.celeritas$emissiveOverlay;
    }

    @Override
    public void celeritas$markActive() {
        this.celeritas$isActive = true;
        if (this.celeritas$emissiveOverlay != null) {
            ((SpriteExtension) this.celeritas$emissiveOverlay.sprite()).celeritas$markActive();
        }
    }

    @Override
    public boolean celeritas$shouldUpdate() {
        if (this.celeritas$isActive) {
            this.celeritas$isActive = false;
            return true;
        } else {
            return false;
        }
    }

    @ModifyReturnValue(method = { "getMinU", "getInterpolatedU" }, at = @At("RETURN"))
    private float markActiveWhenGettingCoords(float original) {
        this.celeritas$markActive();
        return original;
    }
}
