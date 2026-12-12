package net.irisshaders.iris.shaderpack.materialmap;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntMaps;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.ResourceLocation;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class VintageWorldRenderingSettings {
    public static final VintageWorldRenderingSettings INSTANCE = new VintageWorldRenderingSettings();

    private volatile Object2IntMap<IBlockState> blockStateIds = Object2IntMaps.emptyMap();
    private volatile Map<ResourceLocation, BlockRenderLayer> blockRenderLayers = Collections.emptyMap();

    public Object2IntMap<IBlockState> getBlockStateIds() {
        return this.blockStateIds;
    }

    public void setBlockStateIds(Object2IntMap<IBlockState> blockStateIds) {
        Object2IntMap<IBlockState> updatedIds = blockStateIds == null ? Object2IntMaps.emptyMap() : blockStateIds;
        if (this.blockStateIds.equals(updatedIds)) {
            return;
        }

        this.blockStateIds = updatedIds;
        WorldRenderingSettings.INSTANCE.setReloadRequired();
    }

    public Map<ResourceLocation, BlockRenderLayer> getBlockRenderLayers() {
        return this.blockRenderLayers;
    }

    public void setBlockRenderLayers(Map<NamespacedId, BlockRenderType> declarations) {
        Map<ResourceLocation, BlockRenderLayer> layers = new HashMap<>(declarations.size());
        declarations.forEach((id, type) -> layers.put(new ResourceLocation(id.getNamespace(), id.getName()), switch (type) {
            case SOLID -> BlockRenderLayer.SOLID;
            case CUTOUT -> BlockRenderLayer.CUTOUT;
            case CUTOUT_MIPPED -> BlockRenderLayer.CUTOUT_MIPPED;
            case TRANSLUCENT -> BlockRenderLayer.TRANSLUCENT;
        }));
        if (!this.blockRenderLayers.equals(layers)) {
            this.blockRenderLayers = layers.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(layers);
            WorldRenderingSettings.INSTANCE.setReloadRequired();
        }
    }
}
