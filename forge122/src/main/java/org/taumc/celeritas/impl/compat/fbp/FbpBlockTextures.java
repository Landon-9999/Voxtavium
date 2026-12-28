package org.taumc.celeritas.impl.compat.fbp;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.EnumBlockRenderType;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder.Vertex;
import org.embeddedt.embeddium.impl.util.QuadUtil;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.extensions.SpriteExtension;
import org.taumc.celeritas.impl.extensions.TextureMapExtension;
import org.taumc.celeritas.impl.render.terrain.EmissiveTextures;
import org.taumc.celeritas.impl.render.terrain.ctm.ConnectedTextures;
import org.taumc.celeritas.impl.render.terrain.ctm.CtmMesher;

import java.nio.ByteBuffer;
import java.util.BitSet;

public final class FbpBlockTextures {
    public interface Owner {
        FbpBlockTextures celeritas$fbpTextures();
    }

    public interface LayeredPlacement {
        BitSet celeritas$oppositePassQuads();
    }

    private static final int STRIDE = 7;
    private final Vertex[] quad = Vertex.uninitializedQuad();
    private final int[] packed = new int[4 * STRIDE];
    private CtmMesher mesher;

    public static BitSet placement(IBlockAccess world, BlockPos pos, IBlockState state, BufferBuilder buffer) {
        if (!(world instanceof Owner owner) || buffer.getVertexCount() == 0 || buffer.getVertexCount() % 4 != 0
                || !DefaultVertexFormats.BLOCK.equals(buffer.getVertexFormat())) return null;
        var textures = owner.celeritas$fbpTextures();
        textures.mesher = ConnectedTextures.mesher(world, textures.mesher);
        boolean emissive = EmissiveTextures.hasOverlays();
        if (textures.mesher == null && !emissive) return null;
        boolean shaders = CeleritasShadersApi.getInstance().isShaderPackInUse();
        if (textures.mesher == null && shaders) return null;
        var atlas = (TextureMapExtension) Minecraft.getMinecraft().getTextureMapBlocks();
        return textures.transform(pos, state, buffer, atlas, emissive && !shaders,
                shaders ? state.getBlock().getRenderLayer() : null);
    }

    BitSet transform(BlockPos pos, IBlockState state, BufferBuilder buffer, TextureMapExtension atlas,
                     boolean emissive, BlockRenderLayer baseLayer) {
        BitSet oppositePass = null;
        int originalCount = buffer.getVertexCount();
        for (int first = 0; first < originalCount; first += 4) {
            ByteBuffer bytes = buffer.getByteBuffer();
            int start = first * STRIDE * Integer.BYTES;
            float u = 0, v = 0;
            for (int i = 0; i < 4; i++) {
                int offset = start + i * STRIDE * Integer.BYTES;
                Vertex vertex = quad[i];
                vertex.x = bytes.getFloat(offset);
                vertex.y = bytes.getFloat(offset + 4);
                vertex.z = bytes.getFloat(offset + 8);
                vertex.color = bytes.getInt(offset + 12);
                vertex.u = bytes.getFloat(offset + 16);
                vertex.v = bytes.getFloat(offset + 20);
                vertex.light = bytes.getInt(offset + 24);
                u += vertex.u;
                v += vertex.v;
            }
            var sprite = atlas.celeritas$findFromUV(u * 0.25f, v * 0.25f);
            if (sprite == null) continue;
            var face = mesher == null ? null : QuadUtil.findNormalFace(QuadUtil.calculateNormal(quad));
            int count = mesher == null ? 0 : mesher.apply(state, pos, face, sprite, quad);
            if (count == 0) {
                if (emissive) appendEmissive(buffer, quad, sprite);
                continue;
            }
            for (int i = count - 1; i >= 0; i--) {
                var part = mesher.part(i);
                if (baseLayer != null && part.layer != null
                        && (baseLayer == BlockRenderLayer.TRANSLUCENT) != (part.layer == BlockRenderLayer.TRANSLUCENT)) {
                    if (oppositePass == null) oppositePass = new BitSet();
                    oppositePass.set((i == count - 1 ? first : buffer.getVertexCount()) / 4);
                }
                if (part.layer != null) {
                    for (var vertex : part.vertices) {
                        vertex.x += face.getStepX() / 1024.0f;
                        vertex.y += face.getStepY() / 1024.0f;
                        vertex.z += face.getStepZ() / 1024.0f;
                    }
                }
                pack(part.vertices, null);
                if (i == count - 1) {
                    for (int j = 0; j < packed.length; j++) bytes.putInt(start + j * Integer.BYTES, packed[j]);
                } else {
                    buffer.addVertexData(packed);
                }
                if (emissive) appendEmissive(buffer, part.vertices, part.sprite);
            }
        }
        return oppositePass;
    }

    private void appendEmissive(BufferBuilder buffer, Vertex[] vertices, TextureAtlasSprite sprite) {
        var ext = (SpriteExtension) sprite;
        ext.celeritas$markActive();
        var overlay = ext.celeritas$getEmissiveOverlay();
        if (overlay == null) return;
        pack(vertices, overlay);
        buffer.addVertexData(packed);
    }

    private void pack(Vertex[] vertices, EmissiveTextures.Overlay overlay) {
        int i = 0;
        for (Vertex vertex : vertices) {
            packed[i++] = Float.floatToRawIntBits(vertex.x);
            packed[i++] = Float.floatToRawIntBits(vertex.y);
            packed[i++] = Float.floatToRawIntBits(vertex.z);
            packed[i++] = overlay == null ? vertex.color : vertex.color | 0xffffff;
            packed[i++] = Float.floatToRawIntBits(overlay == null ? vertex.u : vertex.u * overlay.scaleU() + overlay.offsetU());
            packed[i++] = Float.floatToRawIntBits(overlay == null ? vertex.v : vertex.v * overlay.scaleV() + overlay.offsetV());
            packed[i++] = overlay == null ? vertex.light : 0xf000f0;
        }
    }

    public TextureAtlasSprite fragment(IBlockAccess world, BlockPos pos, IBlockState state, EnumFacing face,
                                       TextureAtlasSprite original, float jitterX, float jitterY) {
        mesher = ConnectedTextures.mesher(world, mesher);
        if (mesher == null || !mesher.hasCandidates(state) || state.getRenderType() != EnumBlockRenderType.MODEL) {
            return original;
        }
        return fragmentSprite(state, pos, faceQuad(world, state, pos, face), original, jitterX, jitterY);
    }

    TextureAtlasSprite fragmentSprite(IBlockState state, BlockPos pos, BakedQuad source, TextureAtlasSprite original,
                                      float jitterX, float jitterY) {
        if (source == null || source.getSprite() == null || !source.getFormat().hasUvOffset(0)) return original;
        int[] data = source.getVertexData();
        int stride = source.getFormat().getIntegerSize();
        int uv = source.getFormat().getUvOffsetById(0) / Integer.BYTES;
        for (int i = 0; i < 4; i++) {
            var vertex = quad[i];
            int offset = i * stride;
            vertex.x = Float.intBitsToFloat(data[offset]);
            vertex.y = Float.intBitsToFloat(data[offset + 1]);
            vertex.z = Float.intBitsToFloat(data[offset + 2]);
            vertex.u = Float.intBitsToFloat(data[offset + uv]);
            vertex.v = Float.intBitsToFloat(data[offset + uv + 1]);
        }
        int count = mesher.apply(state, pos, QuadUtil.findNormalFace(QuadUtil.calculateNormal(quad)), source.getSprite(), quad);
        if (count == 0) return original;
        for (int i = count - 1; i >= 0; i--) {
            var part = mesher.part(i);
            if (part.layer != null) continue;
            if (count == 1) return part.sprite;
            float u = part.sprite.getInterpolatedU((jitterX + 0.5f) * 4);
            float v = part.sprite.getInterpolatedV((jitterY + 0.5f) * 4);
            var a = part.vertices[0];
            var b = part.vertices[2];
            if (u >= Math.min(a.u, b.u) && u <= Math.max(a.u, b.u)
                    && v >= Math.min(a.v, b.v) && v <= Math.max(a.v, b.v)) return part.sprite;
        }
        return mesher.part(count - 1).sprite;
    }

    private static BakedQuad faceQuad(IBlockAccess world, IBlockState state, BlockPos pos, EnumFacing face) {
        var previous = MinecraftForgeClient.getRenderLayer();
        ForgeHooksClient.setRenderLayer(state.getBlock().getRenderLayer());
        try {
            var actual = state.getActualState(world, pos);
            var model = Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(actual);
            var extended = actual.getBlock().getExtendedState(actual, world, pos);
            long seed = MathHelper.getPositionRandom(pos);
            var sided = model.getQuads(extended, face, seed);
            if (!sided.isEmpty()) return sided.get(0);
            var general = model.getQuads(extended, null, seed);
            for (int i = 0; i < general.size(); i++) {
                if (general.get(i).getFace() == face) return general.get(i);
            }
            return null;
        } finally {
            ForgeHooksClient.setRenderLayer(previous);
        }
    }
}
