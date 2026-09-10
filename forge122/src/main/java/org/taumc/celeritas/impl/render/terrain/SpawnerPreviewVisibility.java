// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public final class SpawnerPreviewVisibility {
    public static boolean isVisible(TileEntity tile, int distance) {
        TileEntityRendererDispatcher dispatcher = TileEntityRendererDispatcher.instance;
        int limit = Math.max(0, Math.min(64, distance));
        if (limit == 0 || tile.getDistanceSq(dispatcher.entityX, dispatcher.entityY, dispatcher.entityZ)
                >= (double) limit * limit) return false;
        World world = tile.getWorld();
        BlockPos origin = tile.getPos();
        if (world == null || origin == null || world != dispatcher.world) return true;
        boolean facing = false;
        for (int axis = 0; axis < 3; axis++) {
            double offset = switch (axis) {
                case 0 -> TileEntityRendererDispatcher.staticPlayerX - origin.getX() - 0.5;
                case 1 -> TileEntityRendererDispatcher.staticPlayerY - origin.getY() - 0.5;
                default -> TileEntityRendererDispatcher.staticPlayerZ - origin.getZ() - 0.5;
            };
            if (Math.abs(offset) <= 0.5) continue;
            facing = true;
            int direction = offset > 0 ? 1 : -1;
            BlockPos neighbor = origin.add(axis == 0 ? direction : 0, axis == 1 ? direction : 0,
                    axis == 2 ? direction : 0);
            if (!world.isBlockLoaded(neighbor, false)) return true;
            IBlockState state = world.getBlockState(neighbor);
            if (!state.isOpaqueCube() || !state.isFullCube()) return true;
        }
        return !facing;
    }
}
