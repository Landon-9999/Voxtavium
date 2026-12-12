package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.layer.GbufferPrograms;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.shaderpack.materialmap.VintageWorldRenderingSettings;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import java.util.IdentityHashMap;

public final class RenderedItemMaterial {
    private static final IdentityHashMap<ResourceLocation, NamespacedId> names = new IdentityHashMap<>();

    private RenderedItemMaterial() {
    }

    public static int id(ItemStack stack) {
        var item = stack.getItem();
        var ids = WorldRenderingSettings.INSTANCE.getItemIds();
        var name = item.getRegistryName();
        if (ids != null && name != null) {
            var key = names.computeIfAbsent(name, id -> new NamespacedId(id.getNamespace(), id.getPath()));
            if (!(item instanceof ItemBlock) || ids.containsKey(key)) return ids.getInt(key);
        }
        if (item instanceof ItemBlock blockItem) {
            var state = blockItem.getBlock().getStateFromMeta(item.getMetadata(stack.getMetadata()));
            return VintageWorldRenderingSettings.INSTANCE.getBlockStateIds().getOrDefault(state, 0);
        }
        return 0;
    }

    public static void applyEntityStack(ItemStack stack) {
        if (GbufferPrograms.hasFallbackItemListener()) set(Math.max(0, id(stack)));
    }

    public static void set(int id) {
        var captured = CapturedRenderingState.INSTANCE;
        if (captured.getCurrentRenderedItem() == id) return;
        captured.setCurrentRenderedItem(id);
        GbufferPrograms.runFallbackItemListener();
    }
}
