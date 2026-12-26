/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.mixin.shaders.texture;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.texture.TextureTracker;
import net.irisshaders.iris.texture.pbr.PBRTextureManager;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.skin.EntityTextures;
import org.taumc.celeritas.impl.render.skin.PlayerSkinTexture;
import org.taumc.celeritas.impl.shader.pbr.VintageSimpleTexture;

@Mixin(TextureManager.class)
public abstract class MixinTextureManagerPBR {
    @Shadow public abstract ITextureObject getTexture(ResourceLocation location);

    @Inject(method = "loadTexture", at = @At("RETURN"))
    private void celeritas$trackMaterialSource(ResourceLocation location, ITextureObject requestedTexture,
                                               CallbackInfoReturnable<Boolean> ci) {
        ITextureObject texture = this.getTexture(location);
        if (ci.getReturnValueZ() && texture != null && texture.getClass() == SimpleTexture.class) {
            int id = texture.getGlTextureId();
            PBRTextureManager.INSTANCE.onDeleteTexture(id);
            ResourceLocation source = ((MixinSimpleTexturePBR) texture).celeritas$getMaterialLocation();
            TextureTracker.INSTANCE.trackTexture(id, new VintageSimpleTexture((SimpleTexture) texture, source));
        }
    }

    @WrapWithCondition(method = "deleteTexture", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/texture/TextureUtil;deleteTexture(I)V"))
    private boolean celeritas$releasePlayerSkin(int id) {
        if (!(TextureTracker.INSTANCE.getTexture(id) instanceof PlayerSkinTexture skin)) return true;
        ((AbstractTexture) skin.getTexture()).deleteGlTexture();
        return false;
    }

    @ModifyVariable(method = "bindTexture", at = @At("HEAD"), argsOnly = true)
    private ResourceLocation celeritas$selectEntityTexture(ResourceLocation location) {
        return GlStateManager.activeTextureUnit == 0 ? EntityTextures.select(location) : location;
    }

    @Inject(method = "bindTexture", at = @At("RETURN"))
    private void celeritas$selectMaterialTextures(ResourceLocation location, CallbackInfo ci) {
        if (!CeleritasVintage.options().advanced.useShaderEntityMaterialIsolation
                || GlStateManager.activeTextureUnit != 0) return;
        var pipeline = IrisCommon.getPipelineManager().getPipelineNullable();
        ITextureObject texture = this.getTexture(location);
        if (pipeline != null && texture != null) {
            pipeline.onSetShaderTexture(texture.getGlTextureId());
        }
    }
}
