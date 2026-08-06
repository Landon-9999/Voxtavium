package org.taumc.celeritas.mixin.compat.betterbiomeblend;

import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.taumc.celeritas.impl.world.cloned.CeleritasBlockAccess;

@Pseudo
@Mixin(targets = "fionathemortal.betterbiomeblend.client.BiomeColor", remap = false)
public abstract class BetterBiomeBlendBiomeColorMixin {
    @Inject(method = "getWorldFromBlockAccess(Lnet/minecraft/world/IBlockAccess;)Lnet/minecraft/world/World;",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void celeritas$getBackingWorld(IBlockAccess blockAccess, CallbackInfoReturnable<World> cir) {
        if (blockAccess instanceof CeleritasBlockAccess) {
            cir.setReturnValue(((CeleritasBlockAccess)blockAccess).getBackingWorld());
        }
    }
}
