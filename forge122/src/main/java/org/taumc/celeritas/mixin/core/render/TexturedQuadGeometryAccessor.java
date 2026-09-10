// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.mixin.core.render;

import net.minecraft.client.model.TexturedQuad;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TexturedQuad.class)
public interface TexturedQuadGeometryAccessor {
    @Accessor("invertNormal")
    boolean celeritas$isNormalInverted();
}
