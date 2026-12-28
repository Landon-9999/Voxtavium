package org.taumc.celeritas.impl.render.terrain.compile;

import org.embeddedt.embeddium.impl.render.chunk.terrain.material.Material;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;

import java.nio.ByteBuffer;

final class CoplanarOverlay {
    private CoplanarOverlay() {}

    static Material select(Vertex[] quad, ByteBuffer solid, int stride, int start, int end, int index,
                           Material original, Material overlay) {
        int candidate = start + index;
        if (candidate < end && matches(quad, solid, stride, candidate)) return overlay;
        for (int i = start; i < end; i++) {
            if (i != candidate && matches(quad, solid, stride, i)) return overlay;
        }
        return original;
    }

    private static boolean matches(Vertex[] quad, ByteBuffer solid, int stride, int index) {
        int base = index * 4 * stride;
        for (int start = 0; start < 4; start++) {
            if (!samePosition(quad[start], solid, base)) continue;
            return samePosition(quad[(start + 1) & 3], solid, base + stride)
                    && samePosition(quad[(start + 2) & 3], solid, base + 2 * stride)
                    && samePosition(quad[(start + 3) & 3], solid, base + 3 * stride);
        }
        return false;
    }

    private static boolean samePosition(Vertex vertex, ByteBuffer solid, int offset) {
        return vertex.x == solid.getFloat(offset) && vertex.y == solid.getFloat(offset + 4)
                && vertex.z == solid.getFloat(offset + 8);
    }
}
