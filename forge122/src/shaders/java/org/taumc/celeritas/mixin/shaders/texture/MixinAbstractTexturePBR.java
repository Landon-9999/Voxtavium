/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.mixin.shaders.texture;

import net.irisshaders.iris.texture.TextureTracker;
import net.irisshaders.iris.texture.pbr.PBRTextureManager;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.skin.PlayerSkinTexture;

@Mixin(AbstractTexture.class)
public abstract class MixinAbstractTexturePBR {
    @Shadow
    protected int glTextureId;

    @Inject(method = "deleteGlTexture", at = @At("HEAD"))
    private void celeritas$releasePBRTextures(CallbackInfo ci) {
        if (this.glTextureId < 0) {
            return;
        }

        if (TextureTracker.INSTANCE.getTexture(this.glTextureId) instanceof PlayerSkinTexture skin) skin.close();
        TextureTracker.INSTANCE.onDeleteTexture(this.glTextureId);
        PBRTextureManager.INSTANCE.onDeleteTexture(this.glTextureId);
    }
}
