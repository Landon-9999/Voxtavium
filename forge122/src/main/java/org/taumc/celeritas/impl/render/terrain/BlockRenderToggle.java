package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.block.Block;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.registry.ForgeRegistries;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class BlockRenderToggle {
    private static final Set<ResourceLocation> DISABLED = ConcurrentHashMap.newKeySet();

    private BlockRenderToggle() {
    }

    public static boolean isDisabled(Block block) {
        ResourceLocation id = block == null ? null : block.getRegistryName();
        return id != null && DISABLED.contains(id);
    }

    public static boolean toggle(ResourceLocation id) {
        if (DISABLED.add(id)) {
            return true;
        }

        DISABLED.remove(id);
        return false;
    }

    public static int clear() {
        int count = DISABLED.size();
        DISABLED.clear();
        return count;
    }

    public static List<String> disabledIds() {
        return DISABLED.stream()
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }

    public static List<String> registeredIds() {
        return ForgeRegistries.BLOCKS.getKeys().stream()
                .map(ResourceLocation::toString)
                .sorted()
                .toList();
    }
}
