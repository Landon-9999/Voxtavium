package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.irisshaders.iris.layer.GbufferPrograms;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.entity.layers.LayerArmorBase;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;
import org.taumc.celeritas.impl.shaders.RenderedItemMaterial;

@Mixin(LayerArmorBase.class)
public abstract class MixinLayerArmorBase_ItemMaterial {
    @WrapWithCondition(method = "renderArmorLayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/ModelBase;render(Lnet/minecraft/entity/Entity;FFFFFF)V"), require = 2)
    private boolean celeritas$drawArmorMaterial(ModelBase model, Entity entity, float limbSwing, float swingAmount,
            float age, float yaw, float pitch, float scale, @Local ItemStack stack) {
        int overlay = EmissiveTextures.modelOverlay();
        boolean trackMaterial = GbufferPrograms.hasFallbackItemListener();
        if (overlay == 0 && !trackMaterial) return true;

        int previous = trackMaterial ? CapturedRenderingState.INSTANCE.getCurrentRenderedItem() : 0;
        try {
            if (trackMaterial) RenderedItemMaterial.applyEntityStack(stack);
            model.render(entity, limbSwing, swingAmount, age, yaw, pitch, scale);
            if (overlay != 0) {
                EmissiveTextures.renderModelOverlay(overlay, model, entity, limbSwing, swingAmount, age, yaw, pitch, scale);
            }
        } finally {
            if (trackMaterial) RenderedItemMaterial.set(previous);
        }
        return false;
    }
}
