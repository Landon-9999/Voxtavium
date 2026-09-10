// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.renderer.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(BufferBuilder.class)
public interface ModelBufferBuilderAccessor {
    @Accessor("xOffset") double celeritas$getModelXOffset();
    @Accessor("yOffset") double celeritas$getModelYOffset();
    @Accessor("zOffset") double celeritas$getModelZOffset();
    @Accessor("isDrawing") boolean celeritas$isModelBufferDrawing();
}
