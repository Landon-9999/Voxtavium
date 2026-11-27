package org.taumc.celeritas.mixin.core.particle;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import java.util.List;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.WorldType;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(World.class)
public abstract class WorldParticleCollisionMixin {
    @Unique
    private static final String celeritas$COLLISION_SCAN = "getCollisionBoxes(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/AxisAlignedBB;ZLjava/util/List;)Z";

    @Inject(method = celeritas$COLLISION_SCAN, at = @At("HEAD"), cancellable = true)
    private void celeritas$skipEmptySection(Entity entity, AxisAlignedBB box, boolean checkOnly,
            List<AxisAlignedBB> collisions, CallbackInfoReturnable<Boolean> cir,
            @Share("collisionChunk") LocalRef<Chunk> cachedChunk) {
        World world = (World) (Object) this;
        if (entity != null || checkOnly || world.getClass() != WorldClient.class
                || world.getWorldType() == WorldType.DEBUG_ALL_BLOCK_STATES) {
            return;
        }

        int sectionX = (MathHelper.floor(box.minX) - 1) >> 4;
        int sectionY = (MathHelper.floor(box.minY) - 1) >> 4;
        int sectionZ = (MathHelper.floor(box.minZ) - 1) >> 4;
        if (sectionY < 0 || sectionX != (MathHelper.ceil(box.maxX) >> 4)
                || sectionY != (MathHelper.ceil(box.maxY) >> 4) || sectionZ != (MathHelper.ceil(box.maxZ) >> 4)) {
            return;
        }

        Chunk chunk = world.getChunkProvider().getLoadedChunk(sectionX, sectionZ);
        if (chunk == null || chunk.getClass() != Chunk.class) {
            return;
        }
        ExtendedBlockStorage[] sections = chunk.getBlockStorageArray();
        if (sectionY < sections.length) {
            ExtendedBlockStorage section = sections[sectionY];
            if (section == Chunk.NULL_BLOCK_STORAGE || section.isEmpty()) {
                cir.setReturnValue(!collisions.isEmpty());
                return;
            }
        }
        cachedChunk.set(chunk);
    }

    @WrapOperation(method = celeritas$COLLISION_SCAN, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getBlockState(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/block/state/IBlockState;"))
    private IBlockState celeritas$getCollisionBlockState(World world, BlockPos pos, Operation<IBlockState> original,
            @Local(argsOnly = true) Entity entity, @Local(argsOnly = true) boolean checkOnly,
            @Share("collisionChunk") LocalRef<Chunk> cachedChunk) {
        if (entity != null || checkOnly || world.getClass() != WorldClient.class || world.isOutsideBuildHeight(pos)) {
            return original.call(world, pos);
        }
        Chunk chunk = cachedChunk.get();
        if (chunk == null || chunk.x != (pos.getX() >> 4) || chunk.z != (pos.getZ() >> 4) || !chunk.isLoaded()) {
            chunk = world.getChunk(pos);
            cachedChunk.set(chunk);
        }
        return chunk.getBlockState(pos);
    }

    @WrapOperation(method = celeritas$COLLISION_SCAN, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/border/WorldBorder;contains(Lnet/minecraft/util/math/BlockPos;)Z"))
    private boolean celeritas$skipNullEntityBorderCheck(WorldBorder border, BlockPos pos, Operation<Boolean> original,
            @Local(argsOnly = true) Entity entity) {
        return entity == null || original.call(border, pos);
    }
}
