package org.taumc.celeritas.mixin.shaders.compat.citnbt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.compat.citnbt.CitRegistry;
import org.taumc.celeritas.impl.render.terrain.SpawnerPreviewGlint;

@Mixin(LayerArmorBase.class)
public abstract class CitArmorShaderGlintMixin {
    @WrapOperation(method = "renderArmorLayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/layers/LayerArmorBase;renderEnchantedGlint(Lnet/minecraft/client/renderer/entity/RenderLivingBase;Lnet/minecraft/entity/EntityLivingBase;Lnet/minecraft/client/model/ModelBase;FFFFFFF)V"))
    private void celeritas$armorGlintShader(RenderLivingBase<?> renderer, EntityLivingBase entity,
            ModelBase model, float limbSwing, float limbSwingAmount, float partialTicks, float age,
            float yaw, float pitch, float scale, Operation<Void> original) {
        if (SpawnerPreviewGlint.isSuppressed()) return;
        WorldRenderingPipeline current = IrisCommon.getPipelineManager().getPipelineNullable();
        if (!CitRegistry.enabled() || !(current instanceof VintageIrisRenderingPipeline pipeline)) {
            original.call(renderer, entity, model, limbSwing, limbSwingAmount, partialTicks, age, yaw, pitch, scale);
            return;
        }
        int previousAlphaState = pipeline.beginVintageItemGlintRendering();
        try {
            original.call(renderer, entity, model, limbSwing, limbSwingAmount, partialTicks, age, yaw, pitch, scale);
        } finally {
            pipeline.endVintageItemGlintRendering(previousAlphaState);
        }
    }
}
