package org.taumc.celeritas.mixin.features.textures;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.color.ItemColors;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.terrain.sprite.SpriteUtil;
import org.taumc.celeritas.impl.render.terrain.SpawnerPreviewGlint;
import org.taumc.celeritas.impl.render.terrain.ItemVertexColors;
import org.taumc.celeritas.impl.render.terrain.ItemGlintGeometryCache;
import org.taumc.celeritas.impl.render.terrain.ItemQuadWriter;
import org.taumc.celeritas.impl.render.terrain.StandardItemModel;
import org.taumc.celeritas.impl.render.terrain.EmissiveItemTextures;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;

import java.util.List;

@Mixin(RenderItem.class)
public abstract class RenderItemMixin {
    @Inject(method = "renderModel(Lnet/minecraft/client/renderer/block/model/IBakedModel;ILnet/minecraft/item/ItemStack;)V",
            at = @At("RETURN"))
    private void celeritas$renderEmissiveItem(IBakedModel model, int color, ItemStack stack, CallbackInfo ci) {
        EmissiveItemTextures.render((RenderItem) (Object) this, model, stack);
    }

    @Shadow
    @Final
    private ItemColors itemColors;

    @Unique
    private final ItemQuadWriter celeritas$itemQuadWriter = new ItemQuadWriter();

    @Unique
    private BufferBuilder.State celeritas$glintGeometry;

    @Unique
    private ItemGlintGeometryCache.Entry celeritas$glintCacheEntry;

    @Unique
    private boolean celeritas$fastGlintActive;

    @Unique
    private final ItemVertexColors celeritas$itemVertexColors = new ItemVertexColors();

    @Unique
    private final ItemGlintGeometryCache celeritas$glintCache = new ItemGlintGeometryCache();

    @Unique
    private boolean celeritas$cacheGlintActive;

    @WrapOperation(method = "renderModel(Lnet/minecraft/client/renderer/block/model/IBakedModel;ILnet/minecraft/item/ItemStack;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/client/ForgeHooksClient;renderLitItem(Lnet/minecraft/client/renderer/RenderItem;Lnet/minecraft/client/renderer/block/model/IBakedModel;ILnet/minecraft/item/ItemStack;)V"))
    private void celeritas$renderStandardItem(RenderItem renderer, IBakedModel model, int color,
                                             ItemStack stack, Operation<Void> original) {
        if (!CeleritasVintage.options().performance.useStandardItemRendering || stack.isEmpty()
                || CeleritasShadersApi.getInstance().isShaderPackInUse()) {
            original.call(renderer, model, color, stack);
            return;
        }
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        List<BakedQuad> quads = buffer.getClass() == BufferBuilder.class ? StandardItemModel.getQuads(model) : null;
        if (quads == null) {
            original.call(renderer, model, color, stack);
            return;
        }
        if (quads.isEmpty()) return;
        float brightnessX = OpenGlHelper.lastBrightnessX;
        float brightnessY = OpenGlHelper.lastBrightnessY;
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.ITEM);
        renderer.renderQuads(buffer, quads, color, stack);
        tessellator.draw();
        OpenGlHelper.lastBrightnessX = brightnessX;
        OpenGlHelper.lastBrightnessY = brightnessY;
    }

    @WrapOperation(method = "renderQuads", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/model/pipeline/LightUtil;renderQuadColor(Lnet/minecraft/client/renderer/BufferBuilder;Lnet/minecraft/client/renderer/block/model/BakedQuad;I)V"))
    private void celeritas$writeItemVertexColors(BufferBuilder buffer, BakedQuad quad, int color,
            Operation<Void> original) {
        if (!CeleritasVintage.options().performance.useFastItemVertexColors
                || !this.celeritas$itemVertexColors.tryAppend(buffer, quad, color)) {
            original.call(buffer, quad, color);
        }
    }

    @Inject(method = "renderEffect", at = @At("HEAD"), cancellable = true)
    private void celeritas$beginGlint(IBakedModel model, CallbackInfo ci) {
        if (SpawnerPreviewGlint.isSuppressed()) {
            ci.cancel();
            return;
        }
        this.celeritas$glintGeometry = null;
        this.celeritas$glintCacheEntry = null;
        this.celeritas$fastGlintActive = CeleritasVintage.options().performance.useFastEnchantmentGlintRendering;
        this.celeritas$cacheGlintActive = this.celeritas$fastGlintActive
                && CeleritasVintage.options().performance.useCachedEnchantmentGlintGeometry
                && !CeleritasShadersApi.getInstance().isShaderPackInUse();
        if (!this.celeritas$cacheGlintActive) this.celeritas$glintCache.clear();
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
            if (this.celeritas$cacheGlintActive) {
                ItemGlintGeometryCache.Entry cached = this.celeritas$glintCache.find(model, color,
                        CeleritasVintage.options().performance.useFastItemVertexColors);
                if (cached != null) {
                    for (var sprite : cached.sprites()) {
                        if (sprite != null) SpriteUtil.markSpriteActive(sprite);
                    }
                    this.celeritas$glintGeometry = cached.geometry();
                    this.celeritas$glintCacheEntry = cached;
                    this.celeritas$drawCachedGlintGeometry();
                    return;
                }
            }
            this.celeritas$glintGeometry = celeritas$buildAndDrawGlintGeometry(instance, model, color);
            if (this.celeritas$cacheGlintActive) {
                this.celeritas$glintCacheEntry = this.celeritas$glintCache.store(model, color,
                        CeleritasVintage.options().performance.useFastItemVertexColors, this.celeritas$glintGeometry);
            }
        } else {
            this.celeritas$drawCachedGlintGeometry();
        }
    }

    @Unique
    private void celeritas$drawCachedGlintGeometry() {
        if (this.celeritas$glintCacheEntry != null
                && CeleritasVintage.options().performance.useRetainedEnchantmentGlintGeometry
                && this.celeritas$glintCacheEntry.drawGpuGeometry()) {
            GlStateManager.resetColor();
            return;
        }
        celeritas$drawGlintGeometry(this.celeritas$glintGeometry);
    }

    @Inject(method = "renderEffect", at = @At("RETURN"))
    private void celeritas$endGlint(IBakedModel model, CallbackInfo ci) {
        this.celeritas$glintGeometry = null;
        this.celeritas$glintCacheEntry = null;
        this.celeritas$fastGlintActive = false;
        this.celeritas$cacheGlintActive = false;
    }

    @Inject(method = "onResourceManagerReload", at = @At("HEAD"))
    private void celeritas$clearGlintCache(CallbackInfo ci) {
        this.celeritas$glintCache.clear();
        this.celeritas$glintGeometry = null;
        this.celeritas$glintCacheEntry = null;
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

    @Inject(method = "renderQuads", at = @At("HEAD"), cancellable = true)
    private void markSpritesActive(BufferBuilder renderer, List<BakedQuad> quads, int color,
            ItemStack stack, CallbackInfo ci) {
        for (int index = 0; index < quads.size(); index++) {
            BakedQuad quad = quads.get(index);
            var sprite = quad.getSprite();
            if (sprite != null) {
                SpriteUtil.markSpriteActive(sprite);
            }
        }
        if (!stack.isEmpty() && CeleritasVintage.options().performance.useBulkItemRendering
                && !CeleritasShadersApi.getInstance().isShaderPackInUse()
                && this.celeritas$itemQuadWriter.tryAppend(renderer, quads, color, stack,
                this.itemColors, EntityRenderer.anaglyphEnable)) {
            ci.cancel();
        }
    }
}
