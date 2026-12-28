package org.taumc.celeritas.impl.render.terrain;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.model.TRSRTransformation;

import javax.vecmath.Matrix4f;
import javax.vecmath.Vector3f;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

public final class ItemLayerGeometryTest extends TextureAtlasSprite {
    private ItemLayerGeometryTest() {
        super("custom");
    }

    public static void main(String[] args) {
        String[] outline = {".#####.", ".#.#.#.", "######.", "..##..#", "#..#..#"};
        var small = sprite(1, outline);
        var quads = bake(small);
        checkMesh(small, quads);
        var large = sprite(64, outline);
        var scaled = bake(large);
        checkMesh(large, scaled);
        if (scaled.size() != quads.size() || bake(sprite(128, "###", "###")).size() != 6) {
            throw new AssertionError("Upscaling a silhouette must not subdivide straight strips");
        }
        var threshold = sprite(1, "###");
        threshold.getFrameTextureData(0)[0][0] = 0x19ffffff;
        threshold.getFrameTextureData(0)[0][1] = 0x1affffff;
        checkMesh(threshold, bake(threshold));
        checkTransform(small, quads);
        checkRectangularUvs(small);
        checkRectangularUvs(sprite(1, "###....", "####...", "#######", ".######", "...####"));
        checkFallbacks();
    }

    private static TextureAtlasSprite sprite(int scale, String... rows) {
        var sprite = makeAtlasSprite(new ResourceLocation("test", "item"));
        int width = rows[0].length() * scale, height = rows.length * scale;
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            if (rows[i / width / scale].charAt(i % width / scale) == '#') pixels[i] = -1;
        }
        sprite.setIconWidth(width);
        sprite.setIconHeight(height);
        sprite.setFramesTextureData(Collections.singletonList(new int[][]{pixels}));
        sprite.initSprite(1024, 512, 100, 64, false);
        return sprite;
    }

    private static List<BakedQuad> bake(TextureAtlasSprite sprite) {
        return ItemLayerGeometry.bake(3, sprite, DefaultVertexFormats.ITEM, Optional.empty(), false);
    }

    private static void checkRectangularUvs(TextureAtlasSprite sprite) {
        var quads = ItemLayerGeometry.bake(3, sprite, DefaultVertexFormats.ITEM, Optional.empty(), true);
        checkMesh(sprite, quads);
        for (var quad : quads) {
            int[] data = quad.getVertexData();
            for (int axis = 4; axis <= 5; axis++) {
                int a = data[axis], b = data[14 + axis];
                int c = data[7 + axis], d = data[21 + axis];
                if (a == b || !(a == c && b == d || a == d && b == c)) {
                    throw new AssertionError("CTM would stretch an intermediate UV on " + quad.getFace());
                }
            }
        }
    }

    private record Point(float x, float y, float z) {
        static Point read(int[] data, int offset) {
            return new Point(Float.intBitsToFloat(data[offset]), Float.intBitsToFloat(data[offset + 1]),
                    Float.intBitsToFloat(data[offset + 2]));
        }

        Vector3f minus(Point other) {
            return new Vector3f(x - other.x, y - other.y, z - other.z);
        }
    }

    private record Edge(Point from, Point to) {}

    private static void checkMesh(TextureAtlasSprite sprite, List<BakedQuad> quads) {
        var edges = new HashMap<Edge, Integer>();
        int[] pixels = sprite.getFrameTextureData(0)[0];
        int width = sprite.getIconWidth(), height = sprite.getIconHeight();
        double frontArea = 0;
        for (var quad : quads) {
            int[] data = quad.getVertexData();
            if (quad.getTintIndex() != 3 || quad.getSprite() != sprite || !quad.shouldApplyDiffuseLighting()
                    || quad.getFormat() != DefaultVertexFormats.ITEM || data.length != 28) {
                throw new AssertionError("Lost item layer attributes");
            }
            Point a = Point.read(data, 0), b = Point.read(data, 7), c = Point.read(data, 14);
            var normal = new Vector3f();
            normal.cross(b.minus(a), c.minus(a));
            var face = quad.getFace();
            if (normal.dot(new Vector3f(face.getXOffset(), face.getYOffset(), face.getZOffset())) <= 0) {
                throw new AssertionError("Inverted or collapsed first triangle: " + face);
            }
            for (int i = 0; i < 4; i++) {
                Point from = Point.read(data, i * 7), to = Point.read(data, (i + 1) % 4 * 7);
                if (face == EnumFacing.SOUTH) frontArea += ((double) from.x * to.y - (double) from.y * to.x) / 2;
                if (!from.equals(to)) {
                    edges.merge(new Edge(from, to), 1, Integer::sum);
                    edges.merge(new Edge(to, from), -1, Integer::sum);
                }
                float u = Float.intBitsToFloat(data[i * 7 + 4]) * 1024 - 100;
                float v = Float.intBitsToFloat(data[i * 7 + 5]) * 512 - 64;
                if (u <= 0 || v <= 0 || u >= width || v >= height || (pixels[(int) v * width + (int) u] >>> 24) <= 25) {
                    throw new AssertionError("UV escaped outline at " + u + ", " + v);
                }
            }
        }
        if (edges.values().stream().anyMatch(balance -> balance != 0)) throw new AssertionError("Unpaired shared edge");
        long solid = Arrays.stream(pixels).filter(pixel -> (pixel >>> 24) > 25).count();
        if (Math.abs(frontArea * pixels.length - solid) > 0.01) throw new AssertionError("Incorrect GUI silhouette area");
    }

    private static void checkTransform(TextureAtlasSprite sprite, List<BakedQuad> original) {
        var matrix = new Matrix4f();
        matrix.setIdentity();
        matrix.m00 = matrix.m22 = 0;
        matrix.m02 = 1;
        matrix.m20 = -1;
        matrix.m03 = 0.25f;
        var rotated = ItemLayerGeometry.bake(3, sprite, DefaultVertexFormats.ITEM, Optional.of(new TRSRTransformation(matrix)), false);
        for (int i = 0; i < original.size(); i++) {
            var quad = rotated.get(i);
            for (int offset = 0; offset < 28; offset += 7) {
                var point = Point.read(original.get(i).getVertexData(), offset);
                var actual = Point.read(quad.getVertexData(), offset);
                if (actual.x != point.z + 0.25f || actual.y != point.y || actual.z != -point.x) {
                    throw new AssertionError("Lost layer transform");
                }
                if (quad.getFace() == EnumFacing.SOUTH && quad.getVertexData()[offset + 6] != 127) {
                    throw new AssertionError("South normal did not rotate east");
                }
            }
        }
    }

    private static void checkFallbacks() {
        var animated = sprite(1, "#.");
        animated.setFramesTextureData(List.of(animated.getFrameTextureData(0), new int[][]{{0, -1}}));
        var custom = new ItemLayerGeometryTest();
        custom.copyFrom(animated);
        custom.setFramesTextureData(Collections.singletonList(animated.getFrameTextureData(0)));
        var noisy = sprite(64, "#");
        int[] pixels = noisy.getFrameTextureData(0)[0];
        for (int i = 0; i < pixels.length; i++) {
            if (((i + i / 64) & 1) == 0) pixels[i] = 0;
        }
        if (bake(animated) != null || bake(custom) != null || bake(noisy) != null || bake(sprite(1, ".")) != null
                || ItemLayerGeometry.bake(0, sprite(1, "#"), DefaultVertexFormats.BLOCK, Optional.empty(), false) != null) {
            throw new AssertionError("Unsupported layers must keep Forge's original bake");
        }
    }
}
