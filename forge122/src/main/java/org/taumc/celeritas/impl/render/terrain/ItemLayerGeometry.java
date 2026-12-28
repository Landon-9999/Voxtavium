package org.taumc.celeritas.impl.render.terrain;

import com.google.common.collect.ImmutableList;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.common.model.TRSRTransformation;
import org.embeddedt.embeddium.api.util.NormI8;
import org.jetbrains.annotations.Nullable;

import javax.vecmath.Vector3f;
import javax.vecmath.Vector4f;
import java.nio.ByteOrder;
import java.util.BitSet;
import java.util.Optional;

public final class ItemLayerGeometry {
    private static final float NORTH_Z = 7.5f / 16;
    private static final float SOUTH_Z = 8.5f / 16;
    private static final float INSET = 1.0f / 32;
    private static final int MAX_QUADS = 4096;

    private final ImmutableList.Builder<BakedQuad> quads = ImmutableList.builder();
    private final TextureAtlasSprite sprite;
    private final int tint, width, height;
    private final int[] pixels;
    private final BitSet columnCuts;
    private final float minU, minV, stepU, stepV;
    private final TRSRTransformation transform;
    private final Vector4f position;
    private final Vector3f normal;
    private int quadCount;

    public static @Nullable ImmutableList<BakedQuad> bake(int tint, TextureAtlasSprite sprite, VertexFormat format,
                                                          Optional<TRSRTransformation> transform, boolean rectangularUvs) {
        if (format != DefaultVertexFormats.ITEM || !StandardItemModel.hasGpuFormat(format)
                || ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN || sprite.getClass() != TextureAtlasSprite.class
                || sprite.hasAnimationMetadata() || sprite.getFrameCount() != 1) return null;
        int width = sprite.getIconWidth(), height = sprite.getIconHeight();
        int[][] frame = sprite.getFrameTextureData(0);
        if (width <= 0 || height <= 0 || frame == null || frame.length == 0 || frame[0] == null
                || frame[0].length != (long) width * height) return null;
        return new ItemLayerGeometry(tint, sprite, width, height, frame[0], transform.orElse(null), rectangularUvs).build();
    }

    private ItemLayerGeometry(int tint, TextureAtlasSprite sprite, int width, int height, int[] pixels,
                              TRSRTransformation transform, boolean rectangularUvs) {
        this.sprite = sprite;
        this.tint = tint;
        this.width = width;
        this.height = height;
        this.pixels = pixels;
        this.columnCuts = rectangularUvs ? columnCuts() : null;
        this.minU = sprite.getMinU();
        this.minV = sprite.getMinV();
        this.stepU = (sprite.getMaxU() - this.minU) / width;
        this.stepV = (sprite.getMaxV() - this.minV) / height;
        this.transform = transform != null && !transform.isIdentity() ? transform : null;
        this.position = this.transform == null ? null : new Vector4f();
        this.normal = this.transform == null ? null : new Vector3f();
    }

    private @Nullable ImmutableList<BakedQuad> build() {
        int[] coveredUntil = new int[width];
        for (int top = 0; top < height; top++) {
            for (int x = 0; x < width;) {
                if (!solid(x, top)) {
                    x++;
                    continue;
                }
                int left = x;
                do x++; while (x < width && solid(x, top));
                if (coveredUntil[left] > top) continue;
                int bottom = top + 1;
                while (bottom < height && sameRun(left, x, bottom)) bottom++;
                coveredUntil[left] = bottom;
                if (!emitRun(left, x, top, bottom)) return null;
            }
        }
        return quadCount == 0 ? null : quads.build();
    }

    private boolean solid(int x, int y) {
        return (pixels[y * width + x] >>> 24) > 25;
    }

    private BitSet columnCuts() {
        BitSet cuts = new BitSet(width + 1);
        for (int x = 1; x < width; x++) {
            for (int y = 0; y < height; y++) {
                if (solid(x - 1, y) != solid(x, y)) {
                    cuts.set(x);
                    break;
                }
            }
        }
        cuts.set(width);
        return cuts;
    }

    private boolean sameRun(int left, int right, int y) {
        if (left > 0 && solid(left - 1, y) || right < width && solid(right, y)) return false;
        for (int x = left; x < right; x++) {
            if (!solid(x, y)) return false;
        }
        return true;
    }

    private int nextBreak(int x, int right, int y) {
        if (x == right || y < 0 || y == height) return right;
        boolean filled = solid(x, y);
        do x++; while (x < right && solid(x, y) == filled);
        return x;
    }

    private boolean emitRun(int left, int right, int top, int bottom) {
        wall(EnumFacing.WEST, left, top, left, bottom);
        wall(EnumFacing.EAST, right, bottom, right, top);
        int upper = left, lower = left;
        while (upper < right || lower < right) {
            if (quadCount > MAX_QUADS - 4) return false;
            int nextUpper, nextLower;
            if (columnCuts != null) {
                nextUpper = nextLower = columnCuts.nextSetBit(upper + 1);
            } else {
                nextUpper = nextBreak(upper, right, top - 1);
                nextLower = nextBreak(lower, right, bottom);
            }
            if (upper < right && (top == 0 || !solid(upper, top - 1))) {
                wall(EnumFacing.UP, nextUpper, top, upper, top);
            }
            if (lower < right && (bottom == height || !solid(lower, bottom))) {
                wall(EnumFacing.DOWN, lower, bottom, nextLower, bottom);
            }
            int first = lower == right ? 2 : 0;
            cap(EnumFacing.SOUTH, SOUTH_Z, first, left, right, top, bottom, upper, nextUpper, lower, nextLower);
            cap(EnumFacing.NORTH, NORTH_Z, first ^ 1, left, right, top, bottom, upper, nextUpper, lower, nextLower);
            upper = nextUpper;
            lower = nextLower;
        }
        return true;
    }

    private void cap(EnumFacing face, float z, int first, int left, int right, int top, int bottom,
                     int upper, int nextUpper, int lower, int nextLower) {
        int[] data = new int[28];
        vertex(data, first, lower, bottom, z, inset(lower, left, right), bottom - INSET);
        vertex(data, first ^ 1, nextLower, bottom, z, inset(nextLower, left, right), bottom - INSET);
        vertex(data, first ^ 2, nextUpper, top, z, inset(nextUpper, left, right), top + INSET);
        vertex(data, first ^ 3, upper, top, z, inset(upper, left, right), top + INSET);
        add(data, face);
    }

    private static float inset(int x, int left, int right) {
        return x == left ? x + INSET : x == right ? x - INSET : x;
    }

    private void wall(EnumFacing face, int x0, int y0, int x1, int y1) {
        float du = Integer.signum(x1 - x0) * INSET, dv = Integer.signum(y1 - y0) * INSET;
        float inwardU = -face.getXOffset(), inwardV = face.getYOffset();
        int[] data = new int[28];
        vertex(data, 0, x0, y0, NORTH_Z, x0 + du + inwardU * 0.375f, y0 + dv + inwardV * 0.375f);
        vertex(data, 1, x1, y1, NORTH_Z, x1 - du + inwardU * 0.375f, y1 - dv + inwardV * 0.375f);
        vertex(data, 2, x1, y1, SOUTH_Z, x1 - du + inwardU * 0.625f, y1 - dv + inwardV * 0.625f);
        vertex(data, 3, x0, y0, SOUTH_Z, x0 + du + inwardU * 0.625f, y0 + dv + inwardV * 0.625f);
        add(data, face);
    }

    private void vertex(int[] data, int index, int x, int y, float z, float u, float v) {
        float px = (float) x / width, py = (float) (height - y) / height;
        if (transform != null) {
            position.set(px, py, z, 1);
            transform.transformPosition(position);
            px = position.x;
            py = position.y;
            z = position.z;
        }
        int offset = index * 7;
        data[offset] = Float.floatToRawIntBits(px);
        data[offset + 1] = Float.floatToRawIntBits(py);
        data[offset + 2] = Float.floatToRawIntBits(z);
        data[offset + 3] = -1;
        data[offset + 4] = Float.floatToRawIntBits(minU + u * stepU);
        data[offset + 5] = Float.floatToRawIntBits(minV + v * stepV);
    }

    private void add(int[] data, EnumFacing face) {
        int packed;
        if (transform != null) {
            normal.set(face.getXOffset(), face.getYOffset(), face.getZOffset());
            transform.transformNormal(normal);
            packed = NormI8.pack(normal.x, normal.y, normal.z);
        } else {
            packed = NormI8.pack(face.getXOffset(), face.getYOffset(), face.getZOffset());
        }
        data[6] = data[13] = data[20] = data[27] = packed;
        quads.add(new BakedQuad(data, tint, face, sprite, true, DefaultVertexFormats.ITEM));
        quadCount++;
    }
}
