package org.taumc.celeritas.mixin.features.textures;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.skin.PlayerSkinTexture;

@Mixin(Render.class)
public abstract class RenderEntityTextureMixin {
    @ModifyReturnValue(method = "bindEntityTexture", at = @At("RETURN"))
    private boolean celeritas$selectPlayerFrame(boolean bound, Entity entity) {
        if (bound && entity instanceof AbstractClientPlayer player) PlayerSkinTexture.selectFrame(player);
        return bound;
    }
}
