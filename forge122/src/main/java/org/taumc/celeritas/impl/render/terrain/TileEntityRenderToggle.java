package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.Minecraft;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class TileEntityRenderToggle {
    private static final Set<ResourceLocation> DISABLED = ConcurrentHashMap.newKeySet();

    private TileEntityRenderToggle() {
    }

    public static boolean isDisabled(TileEntity tileEntity) {
        ResourceLocation id = tileEntity == null ? null : TileEntity.getKey(tileEntity.getClass());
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

    public static List<String> loadedIds() {
        Minecraft client = Minecraft.getMinecraft();
        if (client.world == null) {
            return List.of();
        }

        return client.world.loadedTileEntityList.stream()
                .map(tileEntity -> TileEntity.getKey(tileEntity.getClass()))
                .filter(id -> id != null)
                .map(ResourceLocation::toString)
                .distinct()
                .sorted()
                .toList();
    }
}
