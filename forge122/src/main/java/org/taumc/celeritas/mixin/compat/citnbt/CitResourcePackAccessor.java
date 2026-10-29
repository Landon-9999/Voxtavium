package org.taumc.celeritas.mixin.compat.citnbt;

import net.minecraft.client.resources.AbstractResourcePack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import java.io.File;

@Mixin(AbstractResourcePack.class)
public interface CitResourcePackAccessor {
    @Accessor("resourcePackFile")
    File celeritas$citPackFile();
}
