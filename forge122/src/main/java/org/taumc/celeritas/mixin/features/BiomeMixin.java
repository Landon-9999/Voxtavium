package org.taumc.celeritas.mixin.features;

import net.minecraft.world.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.world.biome.BiomeIdCache;

@Mixin(Biome.class)
public class BiomeMixin {
    @Inject(method = "getBiomeForId", at = @At("HEAD"), cancellable = true)
    private static void celeritas$getCachedBiome(int id, CallbackInfoReturnable<Biome> cir) {
        if (!CeleritasVintage.options().advanced.useBiomeIdCache) {
            return;
        }

        Biome biome = BiomeIdCache.get(id);
        if (biome != null) {
            cir.setReturnValue(biome);
        }
    }

    @Inject(method = "getBiomeForId", at = @At("RETURN"))
    private static void celeritas$cacheBiome(int id, CallbackInfoReturnable<Biome> cir) {
        if (!CeleritasVintage.options().advanced.useBiomeIdCache) {
            return;
        }

        BiomeIdCache.put(id, cir.getReturnValue());
    }
}
