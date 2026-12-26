package org.taumc.celeritas.mixin.features.mipmaps;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.embeddedt.embeddium.impl.render.chunk.sprite.SpriteTransparencyLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.render.terrain.SpriteMipmaps;

import java.util.List;

@Mixin(TextureAtlasSprite.class)
public abstract class TextureAtlasSpriteMixin implements SpriteExtension, SpriteTransparencyLevel.Holder {
    @Shadow
    protected List<int[][]> framesTextureData;

    @Shadow
    @Final
    private String iconName;

    private SpriteTransparencyLevel embeddium$transparencyLevel = SpriteTransparencyLevel.TRANSLUCENT;

    private boolean celeritas$emissiveMask;
    private boolean celeritas$ctmTile;
    private boolean celeritas$translucentTile;

    @Override
    public void celeritas$setEmissiveMask(boolean emissive) {
        this.celeritas$emissiveMask = emissive;
    }

    @Override
    public void celeritas$registerCtmTile(boolean translucent) {
        this.celeritas$ctmTile = true;
        this.celeritas$translucentTile |= translucent;
    }

    @Inject(method = "generateMipmaps", at = @At("HEAD"))
    private void processSprite(int mipLevel, CallbackInfo ci) {
        if (this.framesTextureData == null) return;
        TextureAtlasSprite sprite = (TextureAtlasSprite) (Object) this;
        boolean terrain = !this.celeritas$translucentTile && (this.celeritas$ctmTile || isBlockTexture(this.iconName));
        this.embeddium$transparencyLevel = SpriteMipmaps.prepare(this.framesTextureData, sprite.getIconWidth(),
                mipLevel, terrain, this.celeritas$emissiveMask);
    }

    private static boolean isBlockTexture(String iconName) {
        if (iconName == null) return false;
        int path = iconName.indexOf(':') + 1;
        return iconName.startsWith("blocks/", path) || iconName.startsWith("block/", path);
    }

    @Override
    public SpriteTransparencyLevel embeddium$getTransparencyLevel() {
        return this.embeddium$transparencyLevel;
    }
}
