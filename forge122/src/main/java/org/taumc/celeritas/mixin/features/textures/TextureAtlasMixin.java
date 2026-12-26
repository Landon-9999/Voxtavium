package org.taumc.celeritas.mixin.features.textures;

import com.google.common.collect.Iterators;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.Stitcher;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import org.taumc.celeritas.impl.render.skin.EntityTextures;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;
import org.taumc.celeritas.impl.render.terrain.ctm.ConnectedTextures;
import org.embeddedt.embeddium.impl.util.collections.quadtree.QuadTree;
import org.embeddedt.embeddium.impl.util.collections.quadtree.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.extensions.TextureMapExtension;

import java.util.Iterator;
import java.util.Map;

@Mixin(TextureMap.class)
public class TextureAtlasMixin implements TextureMapExtension {
    @Shadow
    @Final
    private Map<String, TextureAtlasSprite> mapUploadedSprites;

    @Shadow @Final private Map<String, TextureAtlasSprite> mapRegisteredSprites;
    @Shadow @Final private String basePath;

    @Inject(method = "loadTextureAtlas", at = @At("HEAD"))
    private void celeritas$registerPackTextures(IResourceManager resources, CallbackInfo ci) {
        this.celeritas$quadTree = QuadTree.empty();
        TextureMap atlas = (TextureMap) (Object) this;
        if (atlas == Minecraft.getMinecraft().getTextureMapBlocks()) {
            ConnectedTextures.register(atlas, resources);
            EntityTextures.reload(resources);
        }
        EmissiveTextures.register(atlas, resources, this.mapRegisteredSprites, this.basePath);
    }

    private QuadTree<TextureAtlasSprite> celeritas$quadTree;

    private int celeritas$width, celeritas$height;

    @Inject(method = "loadTextureAtlas", at = @At("RETURN"))
    private void generateQuadTree(CallbackInfo ci, @Local(ordinal = 0) Stitcher stitcher) {
        TextureMap atlas = (TextureMap) (Object) this;
        if (atlas == Minecraft.getMinecraft().getTextureMapBlocks()) ConnectedTextures.finishRegistration(atlas);
        EmissiveTextures.finishRegistration(atlas);
        this.celeritas$width = stitcher.getCurrentWidth();
        this.celeritas$height = stitcher.getCurrentHeight();
        Rect2i treeRect = new Rect2i(0, 0, celeritas$width, celeritas$height);
        int minSize = this.mapUploadedSprites.values().stream().mapToInt(sprite -> Math.max(sprite.getIconWidth(), sprite.getIconHeight())).min().getAsInt();
        this.celeritas$quadTree = new QuadTree<>(treeRect, minSize, this.mapUploadedSprites.values(), sprite -> new Rect2i(sprite.getOriginX(), sprite.getOriginY(), sprite.getIconWidth(), sprite.getIconHeight()));
    }

    @Override
    public QuadTree<TextureAtlasSprite> celeritas$getQuadTree() {
        return celeritas$quadTree;
    }

    @Override
    public TextureAtlasSprite celeritas$findFromUV(float u, float v) {
        return this.celeritas$quadTree.find((int) Math.floor(u * this.celeritas$width), (int) Math.floor(v * this.celeritas$height));
    }

    @Override
    public int celeritas$getWidth() {
        return this.celeritas$width;
    }

    @Override
    public int celeritas$getHeight() {
        return this.celeritas$height;
    }

    @ModifyExpressionValue(method = "updateAnimations", at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"))
    private Iterator<TextureAtlasSprite> getFilteredIterator(Iterator<TextureAtlasSprite> iterator) {
        if (CeleritasVintage.options().performance.animateOnlyVisibleTextures) {
            return Iterators.filter(iterator, sprite -> ((SpriteExtension)sprite).celeritas$shouldUpdate());
        } else {
            return iterator;
        }
    }
}
