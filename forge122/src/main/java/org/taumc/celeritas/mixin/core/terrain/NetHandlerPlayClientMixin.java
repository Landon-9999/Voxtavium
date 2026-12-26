package org.taumc.celeritas.mixin.core.terrain;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.play.server.SPacketChunkData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

@Mixin(NetHandlerPlayClient.class)
public abstract class NetHandlerPlayClientMixin {
    @WrapOperation(method = "handleChunkData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/WorldClient;markBlockRangeForRenderUpdate(IIIIII)V"))
    private void celeritas$trackChangedSections(WorldClient world, int minX, int minY, int minZ,
            int maxX, int maxY, int maxZ, Operation<Void> original, @Local(argsOnly = true) SPacketChunkData packet) {
        var renderer = CeleritasWorldRenderer.instanceNullable();
        var previous = renderer == null ? null : renderer.swapChunkUpdate(packet);
        try {
            original.call(world, minX, minY, minZ, maxX, maxY, maxZ);
        } finally {
            if (renderer != null) renderer.swapChunkUpdate(previous);
        }
    }
}
