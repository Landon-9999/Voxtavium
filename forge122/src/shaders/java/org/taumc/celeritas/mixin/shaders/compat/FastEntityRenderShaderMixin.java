package org.taumc.celeritas.mixin.shaders.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.compat.fastentityrender.FastEntityRenderShaderBatchOwner;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;
import org.taumc.celeritas.impl.shaders.EntityMaterialProgramAttributes;
import org.taumc.celeritas.impl.shaders.FastEntityMaterialBatch;

@Pseudo
@Mixin(targets = "meldexun.fastentityrender.renderer.FastModelRenderer", remap = false)
public abstract class FastEntityRenderShaderMixin implements FastEntityRenderShaderBatchOwner {
    @Shadow protected int vertexSize;
    @Shadow protected int verticesBatch;
    @Unique private FastEntityMaterialBatch celeritas$shaderBatch;
    @Unique private boolean celeritas$shaderBatchActive;

    @Inject(method = "startBatch", at = @At("RETURN"))
    private void celeritas$beginShaderBatch(CallbackInfo ci) {
        celeritas$shaderBatchActive = vertexSize == 24
                && CeleritasVintage.options().advanced.useFastEntityRenderShaders
                && CeleritasShadersApi.getInstance().isShaderPackInUse();
        if (celeritas$shaderBatchActive) {
            if (celeritas$shaderBatch == null) celeritas$shaderBatch = new FastEntityMaterialBatch();
            celeritas$shaderBatch.begin();
        }
    }

    @Inject(method = "bufferVertex", at = @At("HEAD"), cancellable = true)
    private void celeritas$bufferShaderVertex(float x, float y, float z, float u, float v, int normal, CallbackInfo ci) {
        if (celeritas$shaderBatchActive) {
            celeritas$shaderBatch.vertex(x, y, z, u, v, normal);
            verticesBatch++;
            ci.cancel();
        }
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lmeldexun/fastentityrender/renderer/FastModelRenderer;ensureCapacity(J)V"))
    private void celeritas$ensureNativeCapacity(@Coerce Object renderer, long capacity, Operation<Void> original) {
        if (!celeritas$shaderBatchActive) original.call(renderer, capacity);
    }

    @Override
    public void celeritas$deleteShaderBatch() {
        if (celeritas$shaderBatch != null) {
            celeritas$shaderBatch.delete();
            celeritas$shaderBatch = null;
        }
        celeritas$shaderBatchActive = false;
    }

    @WrapOperation(method = "endBatch", at = @At(value = "INVOKE",
            target = "Lmeldexun/fastentityrender/renderer/FastModelRenderer;renderBatch()V"))
    private void celeritas$drawShaderBatch(@Coerce Object renderer, Operation<Void> original) {
        if (celeritas$shaderBatchActive) {
            try {
                celeritas$shaderBatch.draw(CeleritasVintage.options().advanced.useShaderEntityTangents
                        ? EntityMaterialProgramAttributes.current() : 0, VintageHandRenderer.isTessellating());
            } finally {
                celeritas$shaderBatchActive = false;
            }
        } else {
            int overlay = EmissiveTextures.tileModelOverlay();
            original.call(renderer);
            if (overlay != 0) EmissiveTextures.drawModelOverlay(overlay, () -> original.call(renderer), true);
        }
    }

    @Inject(method = "endBatch", at = @At("RETURN"))
    private void celeritas$finishShaderBatch(CallbackInfo ci) {
        celeritas$shaderBatchActive = false;
    }
}
