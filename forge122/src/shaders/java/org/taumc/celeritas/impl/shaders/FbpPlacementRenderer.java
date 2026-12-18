package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.shadows.CommonShadowRenderer;
import net.irisshaders.iris.uniforms.CameraUniforms;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.embeddedt.embeddium.impl.render.chunk.RenderSection;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.fbp.FbpBlockTextures;
import org.taumc.celeritas.impl.render.terrain.CeleritasWorldRenderer;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ByteOrder;
import java.util.BitSet;
import java.util.concurrent.ConcurrentHashMap;

public final class FbpPlacementRenderer {
    private static final int MAX_PLACEMENTS = 256;
    private static final int MAX_VERTICES = 16384;
    private static final ConcurrentHashMap<BlockPos, Placement> PLACEMENTS = new ConcurrentHashMap<>();
    private static final VertexFormat FORMAT = new VertexFormat(DefaultVertexFormats.BLOCK)
            .addElement(DefaultVertexFormats.NORMAL_3B).addElement(DefaultVertexFormats.PADDING_1B);
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    private static final BufferBuilder BUFFER = new BufferBuilder(32768);
    private static final WorldVertexBufferUploader UPLOADER = new WorldVertexBufferUploader();
    private static volatile WorldClient world;
    private static int frame = -1;
    private static int terrainUploadFrame = -1;

    private FbpPlacementRenderer() {
    }

    public interface AnimatedPlacement {
        BlockPos celeritas$getPlacementPos();
    }

    public static boolean needsCapture(Object particle) {
        return particle instanceof AnimatedPlacement placement && enabled()
                && ownedPlacement(particle, placement.celeritas$getPlacementPos()) != null;
    }

    public static boolean enabled() {
        return IrisCommon.getPipelineManager().getPipelineNullable() instanceof VintageIrisRenderingPipeline pipeline
                && pipeline.supportsFbpPlacement();
    }

    public static void prepareShadowTerrain(CeleritasWorldRenderer renderer) {
        terrainUploadFrame = -1;
        if (!enabled() || world != Minecraft.getMinecraft().world || PLACEMENTS.isEmpty()) return;
        renderer.getRenderSectionManager().uploadChunks();
        terrainUploadFrame = SystemTimeUniforms.COUNTER.getAsInt();
    }

    public static boolean deferTerrainUploads() {
        return terrainUploadFrame == SystemTimeUniforms.COUNTER.getAsInt()
                && world == Minecraft.getMinecraft().world && enabled();
    }

    public static void register(Block dummy, BlockPos pos, IBlockState state, Object particle) {
        if (!enabled()) return;
        WorldClient current = Minecraft.getMinecraft().world;
        if (world != current) {
            clear();
            world = current;
        }
        if (current != null && (PLACEMENTS.size() < MAX_PLACEMENTS || PLACEMENTS.containsKey(pos))) {
            BlockPos immutablePos = pos.toImmutable();
            PLACEMENTS.compute(immutablePos, (key, previous) ->
                    previous != null && previous.owner == particle && previous.state == state && previous.dummy == dummy
                            ? previous : new Placement(dummy, immutablePos, state, particle));
        }
    }

    private static Placement ownedPlacement(Object particle, BlockPos pos) {
        if (world != Minecraft.getMinecraft().world) return null;
        Placement placement = PLACEMENTS.get(pos);
        return placement != null && placement.owner == particle ? placement : null;
    }

    public static IBlockState lightState(Block dummy, IBlockAccess access, BlockPos pos) {
        if (!enabled() || world == null) return null;
        if (access instanceof net.minecraft.world.World && access != world) return null;
        Placement placement = PLACEMENTS.get(pos);
        return placement != null && placement.dummy == dummy && placement.state.getBlock() != dummy
                ? placement.state : null;
    }

    public record PlacementLight(Block dummy, IBlockState state) {
    }

    public static java.util.Map<BlockPos, PlacementLight> snapshotLighting(net.minecraft.world.World source,
            net.minecraft.world.gen.structure.StructureBoundingBox volume) {
        if (source != world || !enabled() || PLACEMENTS.isEmpty()) return java.util.Map.of();
        var snapshot = new java.util.HashMap<BlockPos, PlacementLight>();
        PLACEMENTS.forEach((pos, placement) -> {
            if (volume.isVecInside(pos)) {
                snapshot.put(pos, new PlacementLight(placement.dummy, placement.state));
            }
        });
        return java.util.Map.copyOf(snapshot);
    }

    public static boolean capture(Object particle, BlockPos pos, IBlockState state, BufferBuilder buffer) {
        if (!enabled() || CommonShadowRenderer.ACTIVE || world != Minecraft.getMinecraft().world) return false;
        Placement placement = ownedPlacement(particle, pos);
        if (placement == null || placement.state != state || placement.fallback) return false;
        if (placement.restored) {
            buffer.finishDrawing();
            buffer.reset();
            return true;
        }
        if (!buffer.getVertexFormat().equals(DefaultVertexFormats.BLOCK)
                || buffer.getVertexCount() == 0 || buffer.getVertexCount() % 4 != 0
                || buffer.getVertexCount() > MAX_VERTICES) {
            placement.fallback = true;
            return false;
        }
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, MATRIX);
        Matrix4f pose = new Matrix4f(CapturedRenderingState.INSTANCE.getGbufferModelView()).invert()
                .mul(new Matrix4f(MATRIX));
        Vector3d camera = CameraUniforms.getUnshiftedCameraPosition();
        pose.m30((float) (pose.m30() + camera.x - pos.getX()));
        pose.m31((float) (pose.m31() + camera.y - pos.getY()));
        pose.m32((float) (pose.m32() + camera.z - pos.getZ()));
        BitSet oppositePass = particle instanceof FbpBlockTextures.LayeredPlacement layered
                ? layered.celeritas$oppositePassQuads() : null;
        placement.pending = Snapshot.capture(buffer, pose, state.getBlock().getRenderLayer(), oppositePass);
        buffer.finishDrawing();
        buffer.reset();
        return true;
    }

    public static void beforeRestore(Object particle, BlockPos pos, IBlockState state) {
        Placement placement = ownedPlacement(particle, pos);
        if (placement == null || !enabled()) return;
        beforeRestore(placement, state);
    }

    private static void beforeRestore(Placement placement, IBlockState state) {
        BlockPos pos = placement.pos;
        if (state.getBlock() == placement.dummy) {
            placement.dummySection = section(pos);
            placement.dummyAfter = placement.dummySection == null ? -1 : placement.dummySection.getLastSubmittedFrame();
            return;
        }
        if (placement.state != state) return;
        placement.section = section(pos);
        placement.restoreAfter = placement.section == null ? -1 : placement.section.getLastSubmittedFrame();
    }

    public static void afterRestore(Object particle, BlockPos pos, IBlockState state, boolean success) {
        Placement placement = ownedPlacement(particle, pos);
        if (!success || placement == null || !enabled()) return;
        afterRestore(placement, state);
    }

    private static void afterRestore(Placement placement, IBlockState state) {
        if (state.getBlock() == placement.dummy) {
            placement.dummyInstalled = true;
            placement.restored = false;
            return;
        }
        if (placement.state != state) return;
        placement.restored = true;
        placement.pending = settledSnapshot(placement);
    }

    private static Snapshot settledSnapshot(Placement placement) {
        BlockPos pos = placement.pos;
        IBlockState state = placement.state;
        BUFFER.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        BUFFER.setTranslation(-pos.getX(), -pos.getY(), -pos.getZ());
        try {
            Minecraft.getMinecraft().getBlockRendererDispatcher().getBlockModelRenderer().renderModel(
                    world, Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(state),
                    state, pos, BUFFER, false);
            BitSet oppositePass = FbpBlockTextures.placement(world, pos, state, BUFFER);
            if (BUFFER.getVertexCount() > MAX_VERTICES || BUFFER.getVertexCount() % 4 != 0) {
                placement.fallback = true;
                return null;
            }
            return Snapshot.capture(BUFFER, new Matrix4f(), state.getBlock().getRenderLayer(), oppositePass);
        } finally {
            BUFFER.finishDrawing();
            BUFFER.reset();
            BUFFER.setTranslation(0, 0, 0);
        }
    }

    private static RenderSection section(BlockPos pos) {
        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        return renderer == null || renderer.getRenderSectionManager() == null ? null
                : renderer.getRenderSectionManager().getRenderSection(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
    }

    private static void prepare() {
        if (!enabled() || world != Minecraft.getMinecraft().world) {
            clear();
            return;
        }
        int nextFrame = SystemTimeUniforms.COUNTER.getAsInt();
        if (frame == nextFrame) return;
        frame = nextFrame;
        PLACEMENTS.values().removeIf(placement -> {
            if (!world.isBlockLoaded(placement.pos)) return true;
            IBlockState current = world.getBlockState(placement.pos);
            if (current != placement.state && current.getBlock() != placement.dummy) return true;
            if (!placement.dummyInstalled && world.getTotalWorldTime() - placement.created > 40) return true;
            if (placement.dummyInstalled && !placement.restored && current == placement.state) {
                beforeRestore(placement, current);
                afterRestore(placement, current);
                world.markBlockRangeForRenderUpdate(placement.pos, placement.pos);
            }
            if (placement.pending != null) {
                placement.visible = placement.pending;
                placement.pending = null;
            }
            if (placement.visible == null && placement.dummyInstalled && !placement.fallback) {
                placement.visible = settledSnapshot(placement);
            }
            if (!placement.restored) return false;
            if (placement.visible != null && placement.visible.data.length == 0) return true;
            return placement.mainTerrainReady && (!placement.shadowSeen || placement.shadowTerrainReady);
        });
    }

    public static void render(VintageIrisRenderingPipeline pipeline, boolean translucent) {
        prepare();
        if (PLACEMENTS.isEmpty()) return;
        boolean shadow = CommonShadowRenderer.ACTIVE;
        Vector3d camera = CameraUniforms.getUnshiftedCameraPosition();
        int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        GlStateManager.matrixMode(GL11.GL_TEXTURE);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.setActiveTexture(GL13.GL_TEXTURE1);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.translate(0.03125F, 0.03125F, 0.03125F);
        GlStateManager.scale(0.00390625F, 0.00390625F, 0.00390625F);
        GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        Matrix4f view = shadow ? CommonShadowRenderer.MODELVIEW : CapturedRenderingState.INSTANCE.getGbufferModelView();
        view.get(MATRIX);
        GL11.glLoadMatrixf(MATRIX);
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.disableCull();
        if (translucent) {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        } else {
            GlStateManager.disableBlend();
        }
        try {
            for (Placement placement : PLACEMENTS.values()) {
                Snapshot mesh = placement.visible;
                if (placement.fallback || mesh == null || !mesh.hasPass(translucent)) continue;
                if (!placement.restored && (!placement.dummyInstalled || placement.dummySection == null
                        || placement.dummySection.getLastFullBuildFrame() <= placement.dummyAfter)) continue;
                if (shadow) placement.shadowSeen = true;
                if (placement.restored) {
                    boolean ready = placement.section != null && !placement.section.isDisposed()
                            && placement.section.getLastFullBuildFrame() > placement.restoreAfter
                            && isGeometryListed(placement.section);
                    if (shadow) placement.shadowTerrainReady = ready;
                    else placement.mainTerrainReady = ready;
                    if (ready) continue;
                }
                double dx = placement.pos.getX() - camera.x;
                double dy = placement.pos.getY() - camera.y;
                double dz = placement.pos.getZ() - camera.z;
                if (dx * dx + dy * dy + dz * dz > 256 * 256) continue;
                GlStateManager.pushMatrix();
                GlStateManager.translate(dx, dy, dz);
                try {
                    pipeline.renderFbpPlacement(placement.state, translucent, () -> draw(mesh, translucent));
                } finally {
                    GlStateManager.popMatrix();
                }
            }
        } finally {
            GlStateManager.matrixMode(GL11.GL_TEXTURE);
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE1);
            GlStateManager.popMatrix();
            GlStateManager.setActiveTexture(GL13.GL_TEXTURE0);
            GlStateManager.popMatrix();
            GlStateManager.bindTexture(texture);
            GlStateManager.setActiveTexture(activeTexture);
            GlStateManager.tryBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blend) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
            if (cull) GlStateManager.enableCull(); else GlStateManager.disableCull();
            if (depth) GlStateManager.enableDepth(); else GlStateManager.disableDepth();
            GlStateManager.depthMask(depthMask);
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(matrixMode);
        }
    }

    private static boolean isGeometryListed(RenderSection section) {
        CeleritasWorldRenderer renderer = CeleritasWorldRenderer.instanceNullable();
        if (renderer == null || renderer.getRenderSectionManager() == null) return false;
        var lists = renderer.getRenderSectionManager().getRenderLists().iterator();
        while (lists.hasNext()) {
            var list = lists.next();
            if (list.getRegion() != section.getRegion()) continue;
            var sections = list.sectionsWithGeometryIterator();
            if (sections == null) continue;
            while (sections.hasNext()) {
                if (list.getRegion().getSection(sections.nextByteAsInt()) == section) return true;
            }
        }
        return false;
    }

    private static void draw(Snapshot mesh, boolean translucent) {
        boolean correctAttributes = CeleritasVintage.options().advanced.useShaderFbpVertexAttributes;
        int midAttribute = correctAttributes ? 12 : 11;
        int tangentAttribute = correctAttributes ? 13 : 12;
        FloatBuffer previousMid = BufferUtils.createFloatBuffer(4);
        FloatBuffer previousTangent = BufferUtils.createFloatBuffer(4);
        GL20.glGetVertexAttribfv(midAttribute, GL20.GL_CURRENT_VERTEX_ATTRIB, previousMid);
        GL20.glGetVertexAttribfv(tangentAttribute, GL20.GL_CURRENT_VERTEX_ATTRIB, previousTangent);
        boolean midArray = GL20.glGetVertexAttribi(midAttribute, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED) != 0;
        boolean tangentArray = GL20.glGetVertexAttribi(tangentAttribute, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED) != 0;
        GL20.glDisableVertexAttribArray(midAttribute);
        GL20.glDisableVertexAttribArray(tangentAttribute);
        Vector3f[] vertices = {new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
        Vector3f normal = new Vector3f();
        Vector3f edge = new Vector3f();
        Vector3f tangent = new Vector3f();
        Vector3f bitangent = new Vector3f();
        try {
            int end = translucent ? mesh.data.length : mesh.opaqueEnd;
            for (int base = translucent ? mesh.opaqueEnd : 0; base < end; base += 28) {
                float midU = 0;
                float midV = 0;
                for (int v = 0; v < 4; v++) {
                    int offset = base + v * 7;
                    vertices[v].set(Float.intBitsToFloat(mesh.data[offset]), Float.intBitsToFloat(mesh.data[offset + 1]),
                            Float.intBitsToFloat(mesh.data[offset + 2]));
                    mesh.pose.transformPosition(vertices[v]);
                    midU += Float.intBitsToFloat(mesh.data[offset + 4]) * 0.25f;
                    midV += Float.intBitsToFloat(mesh.data[offset + 5]) * 0.25f;
                }
                vertices[1].sub(vertices[0], normal);
                vertices[2].sub(vertices[0], edge);
                normal.cross(edge);
                if (normal.lengthSquared() > 0.000001f) normal.normalize();
                else normal.set(0, 1, 0);
                vertices[1].sub(vertices[0], tangent);
                float du1 = Float.intBitsToFloat(mesh.data[base + 11]) - Float.intBitsToFloat(mesh.data[base + 4]);
                float dv1 = Float.intBitsToFloat(mesh.data[base + 12]) - Float.intBitsToFloat(mesh.data[base + 5]);
                float du2 = Float.intBitsToFloat(mesh.data[base + 18]) - Float.intBitsToFloat(mesh.data[base + 4]);
                float dv2 = Float.intBitsToFloat(mesh.data[base + 19]) - Float.intBitsToFloat(mesh.data[base + 5]);
                float determinant = du1 * dv2 - du2 * dv1;
                float handedness = 1;
                if (Math.abs(determinant) > 0.00000001f) {
                    bitangent.set(edge).mul(du1).fma(-du2, tangent).div(determinant);
                    tangent.mul(dv2).fma(-dv1, edge).div(determinant);
                    tangent.fma(-tangent.dot(normal), normal).normalize();
                    handedness = normal.cross(tangent, edge).dot(bitangent) < 0 ? -1 : 1;
                }
                if (!tangent.isFinite() || tangent.lengthSquared() < 0.000001f || Math.abs(determinant) <= 0.00000001f) {
                    tangent.set(Math.abs(normal.y) < 0.9f ? 0 : 1, Math.abs(normal.y) < 0.9f ? 1 : 0, 0)
                            .cross(normal).normalize();
                }
                GL20.glVertexAttrib4f(midAttribute, midU, midV, 0, 1);
                GL20.glVertexAttrib4f(tangentAttribute, tangent.x, tangent.y, tangent.z, handedness);
                BUFFER.begin(GL11.GL_QUADS, FORMAT);
                for (int v = 0; v < 4; v++) {
                    int offset = base + v * 7;
                    int color = mesh.data[offset + 3];
                    int light = mesh.data[offset + 6];
                    Vector3f vertex = vertices[v];
                    BUFFER.pos(vertex.x, vertex.y, vertex.z).color(color & 255, color >>> 8 & 255, color >>> 16 & 255, color >>> 24)
                            .tex(Float.intBitsToFloat(mesh.data[offset + 4]), Float.intBitsToFloat(mesh.data[offset + 5]))
                            .lightmap(light >>> 16, light & 65535).normal(normal.x, normal.y, normal.z).endVertex();
                }
                BUFFER.finishDrawing();
                UPLOADER.draw(BUFFER);
            }
        } finally {
            BUFFER.reset();
            GL20.glVertexAttrib4f(midAttribute, previousMid.get(0), previousMid.get(1), previousMid.get(2), previousMid.get(3));
            GL20.glVertexAttrib4f(tangentAttribute, previousTangent.get(0), previousTangent.get(1), previousTangent.get(2), previousTangent.get(3));
            if (midArray) GL20.glEnableVertexAttribArray(midAttribute);
            if (tangentArray) GL20.glEnableVertexAttribArray(tangentAttribute);
        }
    }

    public static void clear() {
        PLACEMENTS.clear();
        world = null;
        frame = -1;
        terrainUploadFrame = -1;
    }

    private record Snapshot(int[] data, Matrix4f pose, int opaqueEnd) {
        static Snapshot capture(BufferBuilder buffer, Matrix4f pose, BlockRenderLayer layer, BitSet oppositePass) {
            int[] data = new int[buffer.getVertexCount() * 7];
            ByteBuffer bytes = buffer.getByteBuffer().duplicate().order(ByteOrder.nativeOrder());
            bytes.position(0);
            var source = bytes.asIntBuffer();
            boolean translucent = layer == BlockRenderLayer.TRANSLUCENT;
            if (oppositePass == null) {
                source.get(data);
                return new Snapshot(data, pose, translucent ? 0 : data.length);
            }
            int oppositeSize = oppositePass.cardinality() * 28;
            int opaqueEnd = translucent ? oppositeSize : data.length - oppositeSize;
            int opaqueOffset = 0, translucentOffset = opaqueEnd;
            for (int i = 0; i < data.length; i += 28) {
                if (translucent != oppositePass.get(i / 28)) {
                    source.get(data, translucentOffset, 28);
                    translucentOffset += 28;
                } else {
                    source.get(data, opaqueOffset, 28);
                    opaqueOffset += 28;
                }
            }
            return new Snapshot(data, pose, opaqueEnd);
        }

        boolean hasPass(boolean translucent) {
            return translucent ? opaqueEnd < data.length : opaqueEnd > 0;
        }
    }

    private static final class Placement {
        final Block dummy;
        final BlockPos pos;
        final IBlockState state;
        final Object owner;
        Snapshot pending;
        Snapshot visible;
        RenderSection section;
        RenderSection dummySection;
        int dummyAfter;
        int restoreAfter;
        boolean restored;
        boolean shadowSeen;
        boolean mainTerrainReady;
        boolean shadowTerrainReady;
        boolean dummyInstalled;
        boolean fallback;
        final long created = world.getTotalWorldTime();

        Placement(Block dummy, BlockPos pos, IBlockState state, Object owner) {
            this.dummy = dummy;
            this.pos = pos;
            this.state = state;
            this.owner = owner;
        }
    }
}
