/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.mixin.shaders.texture;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.data.AnimationMetadataSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureAtlasSprite.class)
public interface MixinTextureAtlasSpritePBRAccessor {
    @Accessor("animationMetadata")
    AnimationMetadataSection celeritas$getAnimationMetadata();

    @Accessor("animationMetadata")
    void celeritas$setAnimationMetadata(AnimationMetadataSection animation);

    @Accessor("frameCounter")
    int celeritas$getFrameCounter();

    @Accessor("frameCounter")
    void celeritas$setFrameCounter(int frame);

    @Accessor("tickCounter")
    int celeritas$getTickCounter();

    @Accessor("tickCounter")
    void celeritas$setTickCounter(int tick);
}
