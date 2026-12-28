package org.taumc.celeritas.mixin.core.terrain;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraftforge.client.model.ItemLayerModel;
import net.minecraftforge.common.model.TRSRTransformation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.render.terrain.ItemLayerGeometry;

import java.util.Optional;

@Mixin(value = ItemLayerModel.class, remap = false)
public abstract class ItemLayerModelMixin {
    @WrapOperation(method = "bake", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/client/model/ItemLayerModel;getQuadsForSprite(ILnet/minecraft/client/renderer/texture/TextureAtlasSprite;Lnet/minecraft/client/renderer/vertex/VertexFormat;Ljava/util/Optional;)Lcom/google/common/collect/ImmutableList;"), require = 0)
    private ImmutableList<BakedQuad> celeritas$joinItemEdges(int tint, TextureAtlasSprite sprite, VertexFormat format,
            Optional<TRSRTransformation> transform, Operation<ImmutableList<BakedQuad>> original) {
        var quads = ItemLayerGeometry.bake(tint, sprite, format, transform, ((SpriteExtension) sprite).celeritas$hasCtmMetadata());
        return quads != null ? quads : original.call(tint, sprite, format, transform);
    }
}
