/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.mixin.shaders.texture;

import net.irisshaders.iris.texture.TextureTracker;
import net.irisshaders.iris.texture.pbr.PBRTextureHolder;
import net.irisshaders.iris.texture.pbr.PBRTextureManager;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.shader.pbr.VintageAtlasTexture;
import org.taumc.celeritas.impl.shader.pbr.VintagePBRAtlasAccess;
import org.taumc.celeritas.impl.shader.pbr.VintagePBRAtlasTexture;
import org.taumc.celeritas.impl.shaders.ShaderWaterSprite;

import java.util.Map;

@Mixin(TextureMap.class)
public abstract class MixinTextureMapPBR implements VintagePBRAtlasAccess {
    @Shadow
    @Final
    private Map<String, TextureAtlasSprite> mapUploadedSprites;

    @Shadow
    @Final
    private String basePath;

    @Override
    public Map<String, TextureAtlasSprite> celeritas$getUploadedSprites() {
        return this.mapUploadedSprites;
    }

    @Override
    public String celeritas$getBasePath() {
        return this.basePath;
    }

    @Inject(method = "loadTextureAtlas", at = @At("HEAD"))
    private void celeritas$registerShaderWater(IResourceManager resourceManager, CallbackInfo ci) {
        ShaderWaterSprite.register((TextureMap) (Object) this, resourceManager);
    }

    @Inject(method = "loadTextureAtlas", at = @At("RETURN"))
    private void celeritas$trackAtlas(IResourceManager resourceManager, CallbackInfo ci) {
        TextureMap atlas = (TextureMap) (Object) this;
        ShaderWaterSprite.finishRegistration(atlas);
        TextureTracker.INSTANCE.trackTexture(atlas.getGlTextureId(), new VintageAtlasTexture(atlas));
    }

    @Inject(method = "updateAnimations", at = @At("RETURN"))
    private void celeritas$updatePBRAnimations(CallbackInfo ci) {
        int textureId = ((TextureMap) (Object) this).getGlTextureId();
        PBRTextureHolder holder = PBRTextureManager.INSTANCE.getHolder(textureId);
        if (holder.normalTexture() instanceof VintagePBRAtlasTexture normalAtlas) {
            normalAtlas.updateAnimations();
        }
        if (holder.specularTexture() instanceof VintagePBRAtlasTexture specularAtlas) {
            specularAtlas.updateAnimations();
        }
        GlStateManager.bindTexture(textureId);
    }
}
