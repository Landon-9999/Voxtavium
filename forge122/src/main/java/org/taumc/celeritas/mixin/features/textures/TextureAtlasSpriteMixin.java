package org.taumc.celeritas.mixin.features.textures;

import com.google.gson.JsonParseException;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.IResource;
import net.minecraftforge.fml.common.Loader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

@Mixin(TextureAtlasSprite.class)
public abstract class TextureAtlasSpriteMixin implements SpriteExtension {
    private boolean celeritas$isActive = false;
    private EmissiveTextures.Overlay celeritas$emissiveOverlay;
    private boolean celeritas$ctmMetadata;

    @Inject(method = "loadSpriteFrames", at = @At("RETURN"))
    private void celeritas$readCtmMetadata(IResource resource, int mipLevels, CallbackInfo ci) {
        this.celeritas$ctmMetadata = false;
        if (!resource.hasMetadata() || ((TextureAtlasSprite) (Object) this).hasAnimationMetadata()
                || !Loader.isModLoaded("ctm")) return;
        try {
            this.celeritas$ctmMetadata = resource.getMetadata("ctm") != null;
        } catch (JsonParseException | IllegalArgumentException ignored) {
        }
    }

    @Override
    public boolean celeritas$hasCtmMetadata() {
        return this.celeritas$ctmMetadata;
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
