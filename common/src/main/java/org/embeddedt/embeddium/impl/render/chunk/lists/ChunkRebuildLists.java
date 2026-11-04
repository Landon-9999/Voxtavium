package org.embeddedt.embeddium.impl.render.chunk.lists;

import org.embeddedt.embeddium.impl.render.chunk.ChunkUpdateType;

import java.util.EnumMap;
import java.util.Map;

/**
 * The list of render sections that need to be rebuilt.
 * @param byUpdateType a map from update type to the appropriate list of sections
 * @param hasAdditionalUpdates whether there were additional updates not queued for efficiency reasons
 */
public record ChunkRebuildLists(Map<ChunkUpdateType, ChunkRebuildQueue> byUpdateType, boolean hasAdditionalUpdates, Map<ChunkUpdateType, Integer> queueOverflowCounts) {
    public int getUpdateCount(ChunkUpdateType type) {
        return byUpdateType.get(type).size() + queueOverflowCounts.getOrDefault(type, 0);
    }

    public void prioritize(double cameraX, double cameraY, double cameraZ) {
        for (var type : ChunkUpdateType.VALUES) {
            this.byUpdateType.get(type).prioritize(cameraX, cameraY, cameraZ);
        }
    }

    public boolean isEmpty() {
        if (hasAdditionalUpdates) {
            return false;
        }
        for (var queue : byUpdateType.values()) {
            if (!queue.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public static ChunkRebuildLists empty() {
        Map<ChunkUpdateType, ChunkRebuildQueue> rebuildLists = new EnumMap<>(ChunkUpdateType.class);

        for (var type : ChunkUpdateType.values()) {
            rebuildLists.put(type, new ChunkRebuildQueue());
        }

        return new ChunkRebuildLists(rebuildLists, false, new EnumMap<>(ChunkUpdateType.class));
    }
}
