package org.taumc.celeritas.impl.compat.betterfoliage;

import net.minecraft.block.Block;
import net.minecraft.block.BlockTallGrass;
import net.minecraft.init.Blocks;
import java.util.ArrayList;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;

public final class BetterFoliageCompat {
    private static final ThreadLocal<Capture> ACTIVE_CAPTURE = new ThreadLocal<>();

    public record MaterialRange(int startVertex, int endVertex, IBlockState state) {}

    public static final class Capture {
        public final ArrayList<MaterialRange> ranges = new ArrayList<>();
        private BufferBuilder buffer;

        public Capture begin(BufferBuilder buffer) {
            Capture previous = ACTIVE_CAPTURE.get();
            this.buffer = buffer;
            this.ranges.clear();
            ACTIVE_CAPTURE.set(this);
            return previous;
        }

        public void end(Capture previous) {
            ACTIVE_CAPTURE.set(previous);
            this.buffer = null;
            this.ranges.clear();
        }
    }

    public static Runnable withShaderMaterial(BufferBuilder buffer, long blockId, boolean enabled, Runnable render) {
        Capture capture = ACTIVE_CAPTURE.get();
        if (!enabled || capture == null || capture.buffer != buffer || blockId < 0 || blockId > 65535) {
            return render;
        }
        Block block = Block.getBlockById((int) blockId);
        if (block == null || block == Blocks.AIR) {
            return render;
        }
        IBlockState state = block == Blocks.TALLGRASS
                ? block.getDefaultState().withProperty(BlockTallGrass.TYPE, BlockTallGrass.EnumType.GRASS)
                : block.getDefaultState();
        return () -> {
            int start = buffer.getVertexCount();
            render.run();
            int end = buffer.getVertexCount();
            if (end > start && start % 4 == 0 && end % 4 == 0) {
                capture.ranges.add(new MaterialRange(start, end, state));
            }
        };
    }

    private BetterFoliageCompat() {
    }

    public static boolean canRenderInLayer(Block block, IBlockState state, BlockRenderLayer layer) {
        return block.canRenderInLayer(state, layer);
    }

    public static boolean renderBlock(BlockRendererDispatcher dispatcher, IBlockState state, BlockPos pos,
                                      IBlockAccess blockAccess, BufferBuilder buffer) {
        return dispatcher.renderBlock(state, pos, blockAccess, buffer);
    }
}
