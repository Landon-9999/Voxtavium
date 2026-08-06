package org.taumc.celeritas.mixin.features.textures;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.sprite.SpriteUtil;

import java.util.List;

@Mixin(RenderItem.class)
public class RenderItemMixin {
    @Inject(method = "renderQuads", at = @At("HEAD"))
    private void markSpritesActive(BufferBuilder renderer, List<BakedQuad> quads, int color,
            ItemStack stack, CallbackInfo ci) {
        for (int index = 0; index < quads.size(); index++) {
            BakedQuad quad = quads.get(index);
            var sprite = quad.getSprite();
            if (sprite != null) {
                SpriteUtil.markSpriteActive(sprite);
            }
        }
    }
}
