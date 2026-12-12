package org.taumc.celeritas.mixin.core.terrain;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import it.unimi.dsi.fastutil.objects.ReferenceLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceSet;
import net.minecraft.client.multiplayer.ChunkProviderClient;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import org.embeddedt.embeddium.impl.render.chunk.map.ChunkStatus;
import org.embeddedt.embeddium.impl.render.chunk.map.ChunkTrackerHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.render.entity.EntityGatherer;

import java.util.List;

@Mixin(ChunkProviderClient.class)
public abstract class ClientChunkManagerMixin implements EntityGatherer.Provider {
    @Shadow
    @Final
    private World world;

    @Unique
    private final ReferenceSet<List<Entity>> celeritas$occupied = new ReferenceLinkedOpenHashSet<>();

    @Override
    public ReferenceSet<List<Entity>> celeritas$getOccupiedSections() {
        return this.celeritas$occupied;
    }

    @Unique
    @SuppressWarnings("unchecked")
    private void celeritas$trackSections(Chunk chunk, ReferenceSet<List<Entity>> occupied) {
        for (var section : chunk.getEntityLists()) {
            ((EntityGatherer.Section<Entity>) section).celeritas$trackOccupancy(occupied);
        }
    }

    @ModifyExpressionValue(method = {"loadChunk", "unloadChunk"}, at = {
            @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;put(JLjava/lang/Object;)Ljava/lang/Object;", remap = false),
            @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2ObjectMap;remove(J)Ljava/lang/Object;", remap = false)
    }, require = 2)
    private Object celeritas$detachPreviousChunk(Object previous) {
        if (previous instanceof Chunk chunk) this.celeritas$trackSections(chunk, null);
        return previous;
    }

    @Inject(method = "loadChunk", at = @At("RETURN"))
    private void afterLoadChunkFromPacket(int x, int z, CallbackInfoReturnable<Chunk> cir) {
        this.celeritas$trackSections(cir.getReturnValue(), this.celeritas$occupied);
        ChunkTrackerHolder.get(this.world).onChunkStatusAdded(x, z, ChunkStatus.FLAG_ALL);
    }

    @Inject(method = "unloadChunk", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/chunk/Chunk;onUnload()V", shift = At.Shift.AFTER))
    private void afterUnloadChunk(int x, int z, CallbackInfo ci) {
        ChunkTrackerHolder.get(this.world).onChunkStatusRemoved(x, z, ChunkStatus.FLAG_ALL);
    }
}

