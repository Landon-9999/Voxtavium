package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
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
    @WrapOperation(method = "renderArmorLayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/ModelBase;render(Lnet/minecraft/entity/Entity;FFFFFF)V"), require = 2)
    private void celeritas$drawArmorMaterial(ModelBase model, Entity entity, float limbSwing, float swingAmount,
            float age, float yaw, float pitch, float scale, Operation<Void> draw, @Local ItemStack stack) {
        int previous = CapturedRenderingState.INSTANCE.getCurrentRenderedItem();
        try {
            RenderedItemMaterial.applyEntityStack(stack);
            draw.call(model, entity, limbSwing, swingAmount, age, yaw, pitch, scale);
            EmissiveTextures.renderModel(model, entity, limbSwing, swingAmount, age, yaw, pitch, scale);
        } finally {
            RenderedItemMaterial.set(previous);
        }
    }
}
