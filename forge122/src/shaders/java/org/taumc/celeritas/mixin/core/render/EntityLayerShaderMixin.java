package org.taumc.celeritas.mixin.core.render;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.layers.LayerRenderer;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.taumc.celeritas.impl.shaders.EntityLayerShaderState;

@Mixin(RenderLivingBase.class)
public abstract class EntityLayerShaderMixin {
    @Redirect(method = "renderLayers", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/layers/LayerRenderer;doRenderLayer(Lnet/minecraft/entity/EntityLivingBase;FFFFFFF)V"))
    private void celeritas$renderShaderLayer(LayerRenderer<EntityLivingBase> layer, EntityLivingBase entity,
            float limbSwing, float limbSwingAmount, float partialTicks, float ageInTicks,
            float netHeadYaw, float headPitch, float scale) {
        var active = IrisCommon.getPipelineManager().getPipelineNullable();
        VintageIrisRenderingPipeline pipeline = active instanceof VintageIrisRenderingPipeline
                ? (VintageIrisRenderingPipeline) active : null;
        int previousState = pipeline == null ? -1 : pipeline.beginVintageEntityLayerRendering();
        VintageIrisRenderingPipeline previousPipeline = EntityLayerShaderState.getActivePipeline();
        if (previousState < 0 && previousPipeline == null) {
            layer.doRenderLayer(entity, limbSwing, limbSwingAmount, partialTicks, ageInTicks,
                    netHeadYaw, headPitch, scale);
            return;
        }
        EntityLayerShaderState.setActivePipeline(previousState < 0 ? null : pipeline);
        try {
            layer.doRenderLayer(entity, limbSwing, limbSwingAmount, partialTicks, ageInTicks,
                    netHeadYaw, headPitch, scale);
        } finally {
            try {
                if (previousState >= 0) {
                    pipeline.endVintageEntityLayerRendering(previousState);
                }
            } finally {
                EntityLayerShaderState.setActivePipeline(previousPipeline);
            }
        }
    }
}
