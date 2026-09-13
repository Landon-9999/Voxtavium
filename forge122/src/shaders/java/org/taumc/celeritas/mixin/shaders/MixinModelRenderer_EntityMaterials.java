/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.mixin.shaders;

import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GLAllocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.shaders.EntityMaterialModelCache;

@Mixin(ModelRenderer.class)
public abstract class MixinModelRenderer_EntityMaterials implements EntityMaterialModelCache.Model {
    @Shadow private boolean compiled;
    @Shadow private int displayList;

    @Inject(method = "compileDisplayList", at = @At("RETURN"))
    private void celeritas$recordMaterialMode(float scale, CallbackInfo ci) {
        EntityMaterialModelCache.compiled(this);
    }

    @Override
    public void celeritas$invalidateMaterialDisplayList() {
        if (this.compiled) {
            GLAllocation.deleteDisplayLists(this.displayList);
            this.compiled = false;
        }
    }
}
