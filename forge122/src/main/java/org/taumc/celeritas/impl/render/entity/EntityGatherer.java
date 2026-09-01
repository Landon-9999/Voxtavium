// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.entity;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.ClassInheritanceMultiMap;
import net.minecraft.world.chunk.Chunk;
import org.taumc.celeritas.mixin.core.terrain.ChunkAccessor;
import org.taumc.celeritas.mixin.core.terrain.ChunkProviderClientAccessor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class EntityGatherer {
    private static final int PASS_COUNT = 2;

    private final List<Entity>[] entitiesByPass;
    private final Consumer<Entity> collector;

    @SuppressWarnings("unchecked")
    public EntityGatherer() {
        this.entitiesByPass = new List[PASS_COUNT];

        for (int pass = 0; pass < PASS_COUNT; pass++) {
            this.entitiesByPass[pass] = new ArrayList<>();
        }

        this.collector = entity -> {
            for (int pass = 0; pass < PASS_COUNT; pass++) {
                if (entity.shouldRenderInPass(pass)) {
                    this.entitiesByPass[pass].add(entity);
                }
            }
        };
    }

    public List<Entity>[] gather(WorldClient world) {
        for (int pass = 0; pass < PASS_COUNT; pass++) {
            this.entitiesByPass[pass].clear();
        }

        if (world.getChunkProvider() instanceof ChunkProviderClientAccessor provider) {
            for (Chunk chunk : provider.celeritas$getLoadedChunks().values()) {
                if (!((ChunkAccessor) chunk).celeritas$getHasEntities()) {
                    continue;
                }

                for (ClassInheritanceMultiMap<Entity> entities : chunk.getEntityLists()) {
                    entities.forEach(this.collector);
                }
            }
        } else {
            world.loadedEntityList.forEach(this.collector);
        }

        return this.entitiesByPass;
    }
}
