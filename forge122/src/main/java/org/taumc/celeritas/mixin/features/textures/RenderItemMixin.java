package org.taumc.celeritas.mixin.features.textures;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.terrain.sprite.SpriteUtil;
import org.taumc.celeritas.impl.render.terrain.SpawnerPreviewGlint;

import java.util.List;

@Mixin(RenderItem.class)
public abstract class RenderItemMixin {
    @Unique
    private BufferBuilder.State celeritas$glintGeometry;

    @Unique
    private boolean celeritas$fastGlintActive;

    @Inject(method = "renderEffect", at = @At("HEAD"), cancellable = true)
    private void celeritas$beginGlint(IBakedModel model, CallbackInfo ci) {
        if (SpawnerPreviewGlint.isSuppressed()) {
            ci.cancel();
            return;
        }
        this.celeritas$glintGeometry = null;
        this.celeritas$fastGlintActive = CeleritasVintage.options().performance.useFastEnchantmentGlintRendering;
    }

    @WrapOperation(
            method = "renderEffect",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderItem;renderModel(Lnet/minecraft/client/renderer/block/model/IBakedModel;I)V"))
    private void celeritas$renderGlintModel(RenderItem instance, IBakedModel model, int color,
            Operation<Void> original) {
        if (!this.celeritas$fastGlintActive) {
            original.call(instance, model, color);
            return;
        }

        if (this.celeritas$glintGeometry == null) {
            this.celeritas$glintGeometry = celeritas$buildAndDrawGlintGeometry(instance, model, color);
        } else {
            celeritas$drawGlintGeometry(this.celeritas$glintGeometry);
        }
    }

    @Inject(method = "renderEffect", at = @At("RETURN"))
    private void celeritas$endGlint(IBakedModel model, CallbackInfo ci) {
        this.celeritas$glintGeometry = null;
        this.celeritas$fastGlintActive = false;
    }

    @Unique
    private static BufferBuilder.State celeritas$buildAndDrawGlintGeometry(RenderItem renderer,
            IBakedModel model, int color) {
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.ITEM);

        for (EnumFacing facing : EnumFacing.VALUES) {
            renderer.renderQuads(buffer, model.getQuads(null, facing, 0L), color, ItemStack.EMPTY);
        }
        renderer.renderQuads(buffer, model.getQuads(null, null, 0L), color, ItemStack.EMPTY);

        BufferBuilder.State geometry = buffer.getVertexState();
        tessellator.draw();
        return geometry;
    }

    @Unique
    private static void celeritas$drawGlintGeometry(BufferBuilder.State geometry) {
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.ITEM);
        buffer.setVertexState(geometry);
        tessellator.draw();
    }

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
