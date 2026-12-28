package org.taumc.celeritas.impl.render.terrain.compile;

import org.embeddedt.embeddium.impl.render.chunk.compile.sorting.QuadPrimitiveType;
import org.embeddedt.embeddium.impl.render.chunk.terrain.TerrainRenderPass;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.parameters.AlphaCutoffParameter;
import org.embeddedt.embeddium.impl.render.chunk.terrain.material.parameters.MaterialParameters;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkMeshFormats;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class CoplanarOverlayTest {
    private static final int STRIDE = 28;
    private static final Material ORIGINAL = new Material(TerrainRenderPass.builder().name("translucent")
            .vertexType(ChunkMeshFormats.COMPACT).primitiveType(QuadPrimitiveType.TRIANGULATED)
            .useReverseOrder(true).useTranslucencySorting(true).build(), AlphaCutoffParameter.ZERO, true);
    private static final Material OVERLAY = ORIGINAL.asOverlay();

    public static void main(String[] args) {
        var solid = ByteBuffer.allocate(4 * 4 * STRIDE).order(ByteOrder.nativeOrder());
        for (int i = 0; i < 4; i++) {
            var tile = tile(i, 0);
            for (var vertex : tile) {
                solid.putFloat(vertex.x).putFloat(vertex.y).putFloat(vertex.z);
                solid.position(solid.position() + STRIDE - 12);
            }
        }
        solid.flip();
        for (int i = 0; i < 4; i++) {
            var quad = tile(i, i);
            for (int index : new int[]{i, 3 - i, 4}) {
                var chosen = select(quad, solid, 0, 4, index);
                if (chosen.pass != ORIGINAL.pass || (chosen.bits() ^ ORIGINAL.bits()) != MaterialParameters.OVERLAY_MASK) {
                    throw new AssertionError("Expected only the CTM overlay bit to change");
                }
            }
            var expected = tile(i, i);
            for (int v = 0; v < quad.length; v++) {
                if (quad[v].x != expected[v].x || quad[v].y != expected[v].y || quad[v].z != expected[v].z) {
                    throw new AssertionError("Overlay geometry moved");
                }
            }
        }
        var other = tile(0, 0);
        if (select(other, solid, 1, 4, 0) != ORIGINAL) throw new AssertionError("Matched a different block's face");
        var reversed = tile(0, 0);
        var swap = reversed[1];
        reversed[1] = reversed[3];
        reversed[3] = swap;
        if (select(reversed, solid, 0, 4, 0) != ORIGINAL) throw new AssertionError("Biased a back face");
        other[2].x -= 0.25f;
        if (select(other, solid, 0, 4, 0) != ORIGINAL) throw new AssertionError("Biased a partial overlap");
        var raised = tile(0, 0);
        for (var vertex : raised) vertex.y += 1.0f / 1024.0f;
        if (select(raised, solid, 0, 4, 0) != ORIGINAL) throw new AssertionError("Biased an already separated layer");
    }

    private static Material select(Vertex[] quad, ByteBuffer solid, int start, int end, int index) {
        return CoplanarOverlay.select(quad, solid, STRIDE, start, end, index, ORIGINAL, OVERLAY);
    }

    private static Vertex[] tile(int quadrant, int rotation) {
        var vertices = Vertex.uninitializedQuad();
        for (int i = 0; i < 4; i++) {
            var vertex = vertices[(i + rotation) & 3];
            vertex.x = (quadrant & 1) * 0.5f + (i >= 2 ? 0.5f : 0);
            vertex.y = 6;
            vertex.z = (quadrant >> 1) * 0.5f + (i == 1 || i == 2 ? 0.5f : 0);
        }
        return vertices;
    }
}
