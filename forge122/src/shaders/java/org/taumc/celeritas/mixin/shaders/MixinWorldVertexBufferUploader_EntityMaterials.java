/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.mixin.shaders;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.irisshaders.iris.pathways.VintageHandRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.taumc.celeritas.impl.shaders.EntityMaterialVertexUploader;
import org.taumc.celeritas.impl.shaders.HandPatchDraw;

@Mixin(WorldVertexBufferUploader.class)
public abstract class MixinWorldVertexBufferUploader_EntityMaterials {
    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;glDrawArrays(III)V"))
    private void celeritas$drawMaterialVertices(int mode, int first, int count, Operation<Void> original,
                                               @Local(argsOnly = true) BufferBuilder buffer) {
        boolean extended = EntityMaterialVertexUploader.begin(buffer);
        try {
            if ((mode == GL11.GL_QUADS || mode == GL11.GL_TRIANGLES) && VintageHandRenderer.isTessellating()) {
                HandPatchDraw.draw(mode, first, count);
            } else {
                original.call(mode, first, count);
            }
        } finally {
            if (extended) EntityMaterialVertexUploader.end();
        }
    }
}
