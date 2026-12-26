package org.taumc.celeritas.mixin.features.textures;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderLivingBase;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.skin.PlayerSkinTexture;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;

@Mixin(RenderLivingBase.class)
public abstract class RenderLivingBaseMixin {
    @WrapWithCondition(method = "renderModel(Lnet/minecraft/entity/EntityLivingBase;FFFFFF)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ModelBase;render(Lnet/minecraft/entity/Entity;FFFFFF)V"))
    private boolean celeritas$renderEmissiveBody(ModelBase model, Entity entity, float limbSwing, float swingAmount,
            float age, float yaw, float pitch, float scale, @Local(ordinal = 0) boolean visible) {
        if (!visible) return true;
        PlayerSkinTexture skin = entity instanceof AbstractClientPlayer ? PlayerSkinTexture.boundOverlay() : null;
        int overlay = skin == null ? EmissiveTextures.modelOverlay() : 0;
        if (skin == null && overlay == 0) return true;

        GlStateManager.pushMatrix();
        try {
            model.render(entity, limbSwing, swingAmount, age, yaw, pitch, scale);
        } finally {
            GlStateManager.popMatrix();
        }

        GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
        try {
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            if (skin != null) {
                skin.renderOverlay(() -> model.render(entity, limbSwing, swingAmount, age, yaw, pitch, scale));
            } else {
                EmissiveTextures.renderModelOverlay(overlay, model, entity, limbSwing, swingAmount, age, yaw, pitch, scale);
            }
        } finally {
            GL11.glPopAttrib();
            GlStateManager.resetColor();
        }
        return false;
    }
}
