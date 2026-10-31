// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraftforge.client.model.BakedItemModel;

import java.util.List;

public final class StandardItemModel {
    private StandardItemModel() {}

    public static List<BakedQuad> getQuads(IBakedModel model) {
        if (model.getClass() != BakedItemModel.class
                && model.getClass() != BakedItemModel.BakedGuiItemModel.class) return null;
        List<BakedQuad> quads = model.getQuads(null, null, 0L);
        if (quads == null || quads.size() > 1024) return null;
        for (int i = 0; i < quads.size(); i++) {
            BakedQuad quad = quads.get(i);
            if (quad == null || quad.getClass() != BakedQuad.class
                    || quad.getFormat() != DefaultVertexFormats.ITEM
                    || quad.getVertexData().length != 28
                    || !quad.shouldApplyDiffuseLighting()) return null;
        }
        return quads;
    }
}
