package org.taumc.celeritas.impl.render.terrain.ctm;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumFacing;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;

public final class CtmQuad {
    public final Vertex[] vertices = Vertex.uninitializedQuad();
    public TextureAtlasSprite sprite;
    public BlockRenderLayer layer;

    void remap(Vertex[] source, TextureAtlasSprite original, TextureAtlasSprite tile, int quadrant,
               EnumFacing face, BlockRenderLayer layer, int tint) {
        this.sprite = tile;
        this.layer = layer;
        float u0 = original.getMinU(), v0 = original.getMinV();
        float invU = 1.0f / (original.getMaxU() - u0), invV = 1.0f / (original.getMaxV() - v0);
        float targetU = tile.getMinU(), targetV = tile.getMinV();
        float spanU = tile.getMaxU() - targetU, spanV = tile.getMaxV() - targetV;
        for (int i = 0; i < 4; i++) {
            Vertex vertex = vertices[i], a = source[i];
            float u = (a.u - u0) * invU, v = (a.v - v0) * invV;
            if (quadrant >= 0) {
                float clippedU = (quadrant & 1) == 0 ? Math.min(0.5f, u) : Math.max(0.5f, u);
                float clippedV = (quadrant & 2) == 0 ? Math.min(0.5f, v) : Math.max(0.5f, v);
                Vertex b = source[(i + 1) & 3], c = source[(i + 2) & 3], d = source[(i + 3) & 3];
                float du = (clippedU - u) / ((c.u - a.u) * invU);
                float dv = (clippedV - v) / ((c.v - a.v) * invV);
                if (Math.abs(b.u - a.u) < Math.abs(d.u - a.u)) {
                    Vertex swap = b;
                    b = d;
                    d = swap;
                }
                vertex.x = interpolate(a.x, b.x, c.x, d.x, du, dv);
                vertex.y = interpolate(a.y, b.y, c.y, d.y, du, dv);
                vertex.z = interpolate(a.z, b.z, c.z, d.z, du, dv);
                vertex.color = interpolateBytes(a.color, b.color, c.color, d.color, du, dv);
                vertex.light = interpolateBytes(a.light, b.light, c.light, d.light, du, dv);
                u = clippedU;
                v = clippedV;
            } else {
                vertex.x = a.x;
                vertex.y = a.y;
                vertex.z = a.z;
                vertex.color = a.color;
                vertex.light = a.light;
            }
            vertex.u = targetU + u * spanU;
            vertex.v = targetV + v * spanV;
            if (layer != null) {
                vertex.x += face.getXOffset() / 1024.0f;
                vertex.y += face.getYOffset() / 1024.0f;
                vertex.z += face.getZOffset() / 1024.0f;
                if (tint != -1) vertex.color = tint(vertex.color, tint);
            }
        }
    }

    private static int tint(int color, int tint) {
        return (color & 0xff000000) | ((color & 255) * (tint >> 16 & 255) / 255)
                | ((color >> 8 & 255) * (tint >> 8 & 255) / 255) << 8
                | ((color >> 16 & 255) * (tint & 255) / 255) << 16;
    }

    private static float interpolate(float a, float b, float c, float d, float u, float v) {
        float upper = a + (b - a) * u;
        return upper + (d + (c - d) * u - upper) * v;
    }

    private static int interpolateBytes(int a, int b, int c, int d, float u, float v) {
        int result = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            result |= Math.round(interpolate(a >> shift & 255, b >> shift & 255,
                    c >> shift & 255, d >> shift & 255, u, v)) << shift;
        }
        return result;
    }
}
