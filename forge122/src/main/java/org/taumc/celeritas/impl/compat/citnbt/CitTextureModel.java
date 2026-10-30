package org.taumc.celeritas.impl.compat.citnbt;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMap;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.client.renderer.block.model.ItemOverrideList;
import net.minecraft.client.renderer.block.model.ModelBlock;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.model.BakedItemModel;
import net.minecraftforge.client.model.IModel;
import net.minecraftforge.client.model.ItemLayerModel;
import net.minecraftforge.client.model.PerspectiveMapWrapper;
import net.minecraftforge.common.model.IModelState;
import net.minecraftforge.common.model.TRSRTransformation;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Optional;
import java.util.function.Function;

public final class CitTextureModel implements IModel {
    private final IModel original;
    private final ResourceLocation texture;

    public CitTextureModel(IModel original, ResourceLocation texture) {
        this.original = original;
        this.texture = texture;
    }

    @Override
    public IModelState getDefaultState() {
        return this.original.getDefaultState();
    }

    @Override
    public Collection<ResourceLocation> getTextures() {
        return ImmutableList.of(this.texture);
    }

    @Override
    public IBakedModel bake(IModelState state, VertexFormat format,
            Function<ResourceLocation, TextureAtlasSprite> textures) {
        IBakedModel generated = new ItemLayerModel(ImmutableList.of(this.texture)).bake(state, format, textures);
        ImmutableList.Builder<BakedQuad> quads = ImmutableList.builder();
        for (BakedQuad quad : generated.getQuads(null, null, 0L)) {
            quads.add(new BakedQuad(quad.getVertexData(), -1, quad.getFace(), quad.getSprite(),
                    quad.shouldApplyDiffuseLighting(), quad.getFormat()));
        }
        return new BakedItemModel(quads.build(), generated.getParticleTexture(),
                cameraTransforms(this.original.asVanillaModel().orElse(null), state), ItemOverrideList.NONE,
                state.apply(Optional.empty()).map(TRSRTransformation::isIdentity).orElse(true));
    }

    static ImmutableMap<TransformType, TRSRTransformation> cameraTransforms(ModelBlock source, IModelState state) {
        if (source == null) return PerspectiveMapWrapper.getTransforms(state);
        var transforms = new EnumMap<TransformType, TRSRTransformation>(TransformType.class);
        transforms.putAll(PerspectiveMapWrapper.getTransforms(source.getAllTransforms()));
        transforms.putAll(PerspectiveMapWrapper.getTransforms(state));
        return ImmutableMap.copyOf(transforms);
    }
}
