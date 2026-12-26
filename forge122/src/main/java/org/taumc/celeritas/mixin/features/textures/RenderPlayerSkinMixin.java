package org.taumc.celeritas.mixin.features.textures;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.entity.RenderPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.skin.PlayerSkinTexture;

@Mixin(RenderPlayer.class)
public abstract class RenderPlayerSkinMixin {
    @Inject(method = {"renderRightArm", "renderLeftArm"}, at = @At("HEAD"))
    private void celeritas$selectArmSkin(AbstractClientPlayer player, CallbackInfo ci) {
        PlayerSkinTexture.selectArm(player);
    }

    @WrapWithCondition(method = {"renderRightArm", "renderLeftArm"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/model/ModelRenderer;render(F)V"))
    private boolean celeritas$renderArmOverlay(ModelRenderer arm, float scale, AbstractClientPlayer player) {
        if (player.isInvisible()) return true;
        PlayerSkinTexture skin = PlayerSkinTexture.boundOverlay();
        if (skin == null) return true;
        arm.render(scale);
        skin.renderOverlay(() -> arm.render(scale));
        return false;
    }
}
