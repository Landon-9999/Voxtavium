// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.shaders.compat;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.fastentityrender.FastEntityRenderCompat;
import org.taumc.celeritas.core.rfb.state.BatchGlState;
import org.taumc.celeritas.impl.render.model.DisplayListState;
import org.taumc.celeritas.impl.render.model.SrpModelPart;
import org.taumc.celeritas.impl.render.model.SrpModelSupport;
import org.taumc.celeritas.impl.shaders.SrpShaderBatch;
import org.taumc.celeritas.mixin.core.render.ModelBufferBuilderAccessor;

@Mixin(ModelRenderer.class)
public abstract class SrpShaderModelRendererMixin {
    @Unique private SrpShaderBatch celeritas$shaderBatch;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void celeritas$batchShaderModel(float scale, CallbackInfo ci) {
        if (FastEntityRenderCompat.isPresent() || !CeleritasVintage.options().advanced.useEntityOptimizations
                || !(IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline pipeline)
                || DisplayListState.isCompiling()) return;
        ModelRenderer root = (ModelRenderer) (Object) this;
        var model = ((SrpModelPart) this).celeritas$getModel();
        if (!SrpModelSupport.supports(model)) return;
        try {
            if (!SrpModelSupport.isRoot(model, root)) return;
        } catch (IllegalAccessException exception) {
            return;
        }
        ModelBufferBuilderAccessor buffer = (ModelBufferBuilderAccessor) Tessellator.getInstance().getBuffer();
        if (buffer.celeritas$isModelBufferDrawing() || buffer.celeritas$getModelXOffset() != 0
                || buffer.celeritas$getModelYOffset() != 0 || buffer.celeritas$getModelZOffset() != 0) return;
        BatchGlState state = BatchGlState.current();
        if (state != null) {
            if (!state.shaderModelViewCompatible()) return;
        } else if (GL11.glGetInteger(GL11.GL_MATRIX_MODE) != GL11.GL_MODELVIEW
                || GL11.glGetInteger(GL11.GL_RENDER_MODE) != GL11.GL_RENDER) return;
        if (GL11.glIsEnabled(GL11.GL_TEXTURE_GEN_S) || GL11.glIsEnabled(GL11.GL_TEXTURE_GEN_T)
                || GL11.glIsEnabled(GL11.GL_TEXTURE_GEN_R) || GL11.glIsEnabled(GL11.GL_TEXTURE_GEN_Q)) return;
        int program = pipeline.getActiveSrpShaderProgram();
        if (program == 0) return;
        if (celeritas$shaderBatch == null) celeritas$shaderBatch = new SrpShaderBatch(root);
        if (celeritas$shaderBatch.render(scale, program)) ci.cancel();
    }
}
