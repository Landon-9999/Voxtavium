package org.taumc.celeritas.mixin.core.render;

import net.minecraft.entity.projectile.EntityFireball;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(EntityFireball.class)
public interface FireballLightAccessor {
    @Invoker("isFireballFiery")
    boolean celeritas$isFireballFiery();
}
