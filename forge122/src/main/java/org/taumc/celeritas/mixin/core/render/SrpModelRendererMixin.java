// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.fastentityrender.FastEntityRenderCompat;
import org.taumc.celeritas.impl.render.model.SrpGpuBatch;
import org.taumc.celeritas.impl.render.model.SrpModelPart;
import org.taumc.celeritas.impl.render.model.SrpModelSupport;
import org.taumc.celeritas.impl.render.model.ModelGeometrySnapshot;

@Mixin(ModelRenderer.class)
public abstract class SrpModelRendererMixin implements SrpModelPart {
    @Shadow @Final private ModelBase baseModel;
    @Shadow private boolean compiled;
    @Unique private boolean celeritas$child;
    @Unique private float[] celeritas$geometry;
    @Unique private int celeritas$geometryRevision;

    @Override
    public ModelBase celeritas$getModel() {
        return this.baseModel;
    }

    @Override
    public boolean celeritas$isSrpModelPart() {
        return SrpModelSupport.isRegistered(this.baseModel);
    }

    @Override
    public void celeritas$markChild() {
        this.celeritas$child = true;
    }

    @Override
    public float[] celeritas$getGeometry() {
        return this.celeritas$geometry;
    }

    @Override
    public int celeritas$getGeometryRevision() {
        return this.celeritas$geometryRevision;
    }

    @Override
    public boolean celeritas$isGeometryCompiled() {
        return this.compiled;
    }

    @Inject(method = "addChild", at = @At("RETURN"))
    private void celeritas$recordParent(ModelRenderer child, CallbackInfo ci) {
        ((SrpModelPart) child).celeritas$markChild();
    }

    @Inject(method = "compileDisplayList", at = @At("RETURN"))
    private void celeritas$captureGeometry(float scale, CallbackInfo ci) {
        if (this.celeritas$isSrpModelPart()) {
            this.celeritas$geometry = ModelGeometrySnapshot.capture((ModelRenderer) (Object) this, scale);
            this.celeritas$geometryRevision++;
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void celeritas$drawGpuModel(float scale, CallbackInfo ci) {
        if (!FastEntityRenderCompat.isPresent() && !this.celeritas$child && CeleritasVintage.options().advanced.useEntityOptimizations
                && this.celeritas$isSrpModelPart()
                && SrpGpuBatch.render((ModelRenderer) (Object) this, scale)) {
            ci.cancel();
        }
    }
}
