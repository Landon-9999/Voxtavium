// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.model;

import net.minecraft.client.model.ModelBox;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.PositionTextureVertex;
import net.minecraft.client.model.TexturedQuad;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.math.Vec3d;
import org.taumc.celeritas.mixin.core.render.ModelBoxGeometryAccessor;
import org.taumc.celeritas.mixin.core.render.TexturedQuadGeometryAccessor;
import org.taumc.celeritas.mixin.core.render.ModelBufferBuilderAccessor;

public final class ModelGeometrySnapshot {
    private ModelGeometrySnapshot() {
    }

    public static float[] capture(ModelRenderer part, float scale) {
        if (part.getClass() != ModelRenderer.class || !Float.isFinite(scale) || part.cubeList.size() > 256) {
            return null;
        }
        int vertices = 0;
        for (ModelBox box : part.cubeList) {
            if (box.getClass() != ModelBox.class) {
                return null;
            }
            TexturedQuad[] quads = ((ModelBoxGeometryAccessor) box).celeritas$getQuads();
            if (quads == null || quads.length > 64) {
                return null;
            }
            for (TexturedQuad quad : quads) {
                if (quad == null || quad.getClass() != TexturedQuad.class || quad.vertexPositions.length != 4) {
                    return null;
                }
                vertices += 4;
            }
        }
        float[] data = new float[vertices * 8];
        ModelBufferBuilderAccessor buffer = (ModelBufferBuilderAccessor) Tessellator.getInstance().getBuffer();
        double x = buffer.celeritas$getModelXOffset();
        double y = buffer.celeritas$getModelYOffset();
        double z = buffer.celeritas$getModelZOffset();
        int offset = 0;
        for (ModelBox box : part.cubeList) {
            for (TexturedQuad quad : ((ModelBoxGeometryAccessor) box).celeritas$getQuads()) {
                PositionTextureVertex[] v = quad.vertexPositions;
                Vec3d a = v[0].vector3D.subtract(v[1].vector3D);
                Vec3d b = v[2].vector3D.subtract(v[1].vector3D);
                Vec3d normal = b.crossProduct(a).normalize();
                float sign = ((TexturedQuadGeometryAccessor) quad).celeritas$isNormalInverted() ? -1 : 1;
                float nx = packedNormal((float) normal.x * sign);
                float ny = packedNormal((float) normal.y * sign);
                float nz = packedNormal((float) normal.z * sign);
                for (PositionTextureVertex vertex : v) {
                    data[offset++] = (float) (vertex.vector3D.x * scale + x);
                    data[offset++] = (float) (vertex.vector3D.y * scale + y);
                    data[offset++] = (float) (vertex.vector3D.z * scale + z);
                    data[offset++] = vertex.texturePositionX;
                    data[offset++] = vertex.texturePositionY;
                    data[offset++] = nx;
                    data[offset++] = ny;
                    data[offset++] = nz;
                }
            }
        }
        for (float value : data) {
            if (!Float.isFinite(value)) {
                return null;
            }
        }
        return data;
    }

    private static float packedNormal(float value) {
        return (byte) (value * 127.0F) / 127.0F;
    }
}
