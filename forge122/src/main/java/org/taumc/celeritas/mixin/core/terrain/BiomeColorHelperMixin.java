package org.taumc.celeritas.mixin.core.terrain;

import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.biome.BiomeColorHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.betterbiomeblend.BetterBiomeBlendCompat;
import org.taumc.celeritas.impl.world.cloned.CeleritasBlockAccess;

@Mixin(value = BiomeColorHelper.class, priority = 1200)
public class BiomeColorHelperMixin {
    /**
     * @author embeddedt
     * @reason reduce allocation rate and use the local biome cache
     */
    @Inject(method = "getColorAtPos", at = @At("HEAD"), cancellable = true)
    private static void celeritas$getColorAtPos(IBlockAccess blockAccess, BlockPos pos,
            BiomeColorHelper.ColorResolver colorResolver, CallbackInfoReturnable<Integer> cir) {
        if (BetterBiomeBlendCompat.isLoaded()) {
            return;
        }

        if (blockAccess instanceof CeleritasBlockAccess) {
            cir.setReturnValue(((CeleritasBlockAccess)blockAccess).getBlockTint(pos, colorResolver));
            return;
        }

        int radius = CeleritasVintage.options().quality.legacyBiomeBlendRadius;
        if (radius == 0) {
            cir.setReturnValue(colorResolver.getColorAtPos(blockAccess.getBiome(pos), pos));
        } else {
            int blockCount = (radius * 2 + 1) * (radius * 2 + 1);

            int i = 0;
            int j = 0;
            int k = 0;

            BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

            for(int z = -radius; z <= radius; z++) {
                for(int x = -radius; x <= radius; x++) {
                    mutablePos.setPos(pos.getX() + x, pos.getY(), pos.getZ() + z);
                    int l = colorResolver.getColorAtPos(blockAccess.getBiome(mutablePos), mutablePos);
                    i += (l & 16711680) >> 16;
                    j += (l & 65280) >> 8;
                    k += l & 255;
                }
            }

            cir.setReturnValue((i / blockCount & 255) << 16 | (j / blockCount & 255) << 8 | k / blockCount & 255);
        }
    }
}
