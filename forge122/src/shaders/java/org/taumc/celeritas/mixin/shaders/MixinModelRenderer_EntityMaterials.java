/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import net.minecraft.client.model.ModelBox;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.Tessellator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;
import org.taumc.celeritas.impl.shaders.EntityMaterialModelCache;

import java.util.List;

@Mixin(ModelRenderer.class)
public abstract class MixinModelRenderer_EntityMaterials implements EntityMaterialModelCache.Model {
    @Shadow private boolean compiled;
    @Shadow private int displayList;
    @Shadow public List<ModelBox> cubeList;

    @Inject(method = "compileDisplayList", at = @At("HEAD"), cancellable = true)
    private void celeritas$skipHandListCompilation(float scale, CallbackInfo ci) {
        if (VintageHandRenderer.isTessellating()) ci.cancel();
    }

    @WrapWithCondition(method = {"render", "renderWithRotation"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;callList(I)V"), require = 0)
    private boolean celeritas$drawModelPart(int list, @Local(argsOnly = true) float scale) {
        if (!VintageHandRenderer.isTessellating()) return !EmissiveTextures.renderTileModelPart(list);
        var buffer = Tessellator.getInstance().getBuffer();
        for (int i = 0; i < this.cubeList.size(); i++) {
            this.cubeList.get(i).render(buffer, scale);
        }
        return false;
    }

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
