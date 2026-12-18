package org.taumc.celeritas.mixin.core.terrain;

import net.minecraft.client.multiplayer.WorldClient;
import org.embeddedt.embeddium.impl.render.chunk.map.ChunkTracker;
import org.embeddedt.embeddium.impl.render.chunk.map.ChunkTrackerHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.taumc.celeritas.impl.compat.fbp.FbpBlockTextures;

@Mixin(WorldClient.class)
public class WorldClientMixin implements ChunkTrackerHolder, FbpBlockTextures.Owner {
    @Unique private FbpBlockTextures celeritas$blockTextures;

    @Override
    public FbpBlockTextures celeritas$fbpTextures() {
        if (this.celeritas$blockTextures == null) this.celeritas$blockTextures = new FbpBlockTextures();
        return this.celeritas$blockTextures;
    }

    private final ChunkTracker celeritas$tracker = new ChunkTracker();

    @Override
    public ChunkTracker sodium$getTracker() {
        return celeritas$tracker;
    }
}
