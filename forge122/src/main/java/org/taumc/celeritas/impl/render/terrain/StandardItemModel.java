// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.block.model.SimpleBakedModel;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.client.renderer.vertex.VertexFormatElement;
import net.minecraftforge.client.model.BakedItemModel;
import net.minecraftforge.client.model.PerspectiveMapWrapper;
import net.minecraft.util.EnumFacing;

import java.util.ArrayList;
import java.util.List;

public final class StandardItemModel {
    private static final List<VertexFormatElement> GPU_FORMAT = List.of(DefaultVertexFormats.POSITION_3F,
            DefaultVertexFormats.COLOR_4UB, DefaultVertexFormats.TEX_2F,
            DefaultVertexFormats.NORMAL_3B, DefaultVertexFormats.PADDING_1B);

    private StandardItemModel() {}

    public static boolean hasGpuFormat(VertexFormat format) {
        return format.getSize() == 28 && format.getElements().equals(GPU_FORMAT);
    }

    public static SimpleBakedModel simpleGeometry(IBakedModel resolved) {
        Class<?> type = resolved.getClass();
        if (type == PerspectiveMapWrapper.class
                || type.getName().equals("net.minecraftforge.client.model.ModelLoader$VanillaModelWrapper$1")) {
            resolved = ((PerspectiveMapWrapper) resolved).parent;
        }
        return resolved.getClass() == SimpleBakedModel.class ? (SimpleBakedModel) resolved : null;
    }

    public static boolean collectSimpleQuads(SimpleBakedModel model, ArrayList<BakedQuad> output) {
        for (EnumFacing face : EnumFacing.VALUES) {
            if (!append(model.getQuads(null, face, 0L), output)) return false;
        }
        return append(model.getQuads(null, null, 0L), output) && !output.isEmpty();
    }

    private static boolean append(List<BakedQuad> quads, ArrayList<BakedQuad> output) {
        if (quads == null || quads.size() > 1024 - output.size()) return false;
        for (int i = 0; i < quads.size(); i++) {
            BakedQuad quad = quads.get(i);
            if (!standardQuad(quad)) return false;
            output.add(quad);
        }
        return true;
    }

    private static boolean standardQuad(BakedQuad quad) {
        return quad != null && quad.getClass() == BakedQuad.class && quad.getFormat() == DefaultVertexFormats.ITEM
                && quad.getVertexData().length == 28 && quad.shouldApplyDiffuseLighting();
    }

    static boolean collectTintRuns(List<BakedQuad> quads, RetainedItemGlint.TintRuns runs) {
        runs.size = 0;
        for (int i = 0; i < quads.size(); i++) {
            BakedQuad quad = quads.get(i);
            if (!runs.append(quad.getTintIndex(), quad.getVertexData())) return false;
        }
        return true;
    }

    public static List<BakedQuad> getQuads(IBakedModel model) {
        if (model.getClass() != BakedItemModel.class
                && model.getClass() != BakedItemModel.BakedGuiItemModel.class) return null;
        List<BakedQuad> quads = model.getQuads(null, null, 0L);
        if (quads == null || quads.size() > 1024) return null;
        for (int i = 0; i < quads.size(); i++) {
            if (!standardQuad(quads.get(i))) return null;
        }
        return quads;
    }
}
