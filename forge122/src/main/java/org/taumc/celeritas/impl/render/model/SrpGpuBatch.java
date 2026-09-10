// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.model;

import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.Tessellator;
import org.apache.logging.log4j.LogManager;
import org.embeddedt.embeddium.impl.gl.profiling.GpuProfiler;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL32C;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.core.rfb.state.BatchGlState;
import org.taumc.celeritas.lwjgl.LWJGLService;
import org.taumc.celeritas.mixin.core.render.ModelBufferBuilderAccessor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

public final class SrpGpuBatch {
    private static final LWJGLService GL = org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;
    private static final int MAX_POSES = 256;
    private static final int MAX_MODEL_PARTS = 1024;
    private static final IdentityHashMap<ModelRenderer, Batch> BATCHES = new IdentityHashMap<>();
    private static final FloatBuffer SCRATCH = BufferUtils.createFloatBuffer(16);
    private static final FloatBuffer ATTRIBUTES = BufferUtils.createFloatBuffer(16);
    private static int program;
    private static int lightingUniform;
    private static int lightsUniform;
    private static int normalUniform;
    private static int rigidUniform;
    private static boolean lastRigid;
    private static final List<Mesh> MESHES = new ArrayList<>();
    private static final java.util.Set<Class<?>> FAILED_MODELS = new java.util.HashSet<>();
    private static boolean lastAdditional;
    private static boolean lastEnabled;
    private static Object lastWorld;
    private static SrpPoseRing poseRing;
    private static boolean lastPersistent;
    private static boolean persistentFailed;
    private static long currentFrame;
    private static long completedFrame;

    private SrpGpuBatch() {
    }

    public static void maintain() {
        boolean enabled = CeleritasVintage.options().advanced.useSrpGpuBatching;
        Object world = Minecraft.getMinecraft().world;
        boolean rigid = CeleritasVintage.options().advanced.useSrpRigidCache;
        boolean additional = CeleritasVintage.options().advanced.useAdditionalSrpModelBatching;
        if (lastEnabled != enabled || lastWorld != world || lastRigid != rigid || lastAdditional != additional) {
            release();
            lastEnabled = enabled;
            lastRigid = rigid;
            lastAdditional = additional;
            lastWorld = world;
        }
        boolean persistent = CeleritasVintage.options().advanced.useSrpPersistentUploads;
        if (lastPersistent != persistent) {
            releasePoseRing();
            lastPersistent = persistent;
        }
    }

    public static void release() {
        releasePoseRing();
        for (Batch batch : BATCHES.values()) batch.delete();
        BATCHES.clear();
        if (program != 0) GL.glDeleteProgram(program);
        program = 0;
        FAILED_MODELS.clear();
    }

    public static void beginFrame(long frame, long completed) {
        currentFrame = frame;
        completedFrame = completed;
        if (poseRing == null) return;
        try {
            poseRing.beginFrame(frame, completed);
        } catch (RuntimeException exception) {
            failPoseRing(exception);
        }
    }

    public static void endFrame() {
        currentFrame = 0;
        if (poseRing == null) return;
        try {
            poseRing.endFrame();
        } catch (RuntimeException exception) {
            failPoseRing(exception);
        }
    }

    private static void releasePoseRing() {
        if (poseRing != null) poseRing.close();
        poseRing = null;
        persistentFailed = false;
    }

    private static void failPoseRing(RuntimeException exception) {
        releasePoseRing();
        persistentFailed = true;
        LogManager.getLogger("Celeritas").warn("SRP persistent uploads disabled until toggle/reload; using legacy uploads", exception);
    }

    private static boolean uploadPersistent(ByteBuffer poses) {
        return uploadPersistent(poses, null);
    }

    private static boolean bindPersistent(SrpPoseRing.Binding binding) {
        if (poseRing == null || persistentFailed || currentFrame == 0) return false;
        try {
            return poseRing.bind(binding);
        } catch (RuntimeException exception) {
            failPoseRing(exception);
            return false;
        }
    }

    private static boolean uploadPersistent(ByteBuffer poses, SrpPoseRing.Binding binding) {
        if (!CeleritasVintage.options().advanced.useSrpPersistentUploads || persistentFailed || currentFrame == 0) return false;
        try {
            if (poseRing == null) {
                if (!SrpPoseRing.supported()) {
                    persistentFailed = true;
                    LogManager.getLogger("Celeritas").info("SRP persistent uploads unavailable; using legacy uploads");
                    return false;
                }
                poseRing = new SrpPoseRing(MAX_POSES * 64);
                poseRing.beginFrame(currentFrame, completedFrame);
                LogManager.getLogger("Celeritas").info("SRP persistent pose uploads active (shared frame completion, 8 pages, at most 8 MiB)");
            }
            return poseRing.uploadAndBind(poses, binding);
        } catch (RuntimeException exception) {
            failPoseRing(exception);
            return false;
        }
    }

    public static boolean render(ModelRenderer root, float scale) {
        if (root.isHidden || !root.showModel) return true;
        var model = ((SrpModelPart) root).celeritas$getModel();
        if (!SrpModelSupport.supports(model)) return fallback("unsupported_model");
        if (FAILED_MODELS.contains(model.getClass())) return fallback("disabled_after_error");
        if (!Float.isFinite(scale)) return fallback("nonfinite_scale");
        if (CeleritasShadersApi.getInstance().isShaderPackInUse()) return fallback("shader_pack");
        if (!GL.isOpenGLVersionSupported(3, 2)) return fallback("unsupported_gl");
        if (((ModelBufferBuilderAccessor) Tessellator.getInstance().getBuffer()).celeritas$isModelBufferDrawing()) return fallback("buffer_busy");
        try {
            BatchGlState state = CeleritasVintage.options().advanced.useSrpDisplayListTracking ? BatchGlState.current() : null;
            if (state == null ? !compatibleState() : !state.compatible()) return fallback("unsupported_state");
            Batch batch = BATCHES.get(root);
            if (batch != null && !batch.matches(scale)) {
                batch.delete();
                BATCHES.remove(root);
                batch = null;
            }
            if (batch == null) {
                if (!SrpModelSupport.isRoot(model, root)) return fallback("unsupported_root");
                long roots = BATCHES.keySet().stream().filter(part -> ((SrpModelPart) part).celeritas$getModel().getClass() == model.getClass()).count();
                if (roots >= SrpModelSupport.rootCacheLimit(model)) return fallback("cache_limit");
                batch = Batch.create(root, scale);
                if (batch == null) return fallback("warmup_or_model");
                BATCHES.put(root, batch);
            } else {
                GpuProfiler.count(GpuProfiler.Counter.SRP_CACHE_HITS);
            }
            if (!batch.updatePoses(scale)) return fallback("nonfinite_pose");
            ensureProgram();
            batch.draw(state);
            if (GpuProfiler.isProfiling()) {
                GpuProfiler.count(GpuProfiler.Counter.SRP_BATCH_DRAWS, model.getClass().getSimpleName());
            }
            return true;
        } catch (RuntimeException | IOException | IllegalAccessException exception) {
            FAILED_MODELS.add(model.getClass());
            LogManager.getLogger("Celeritas").warn("SRP GPU batching disabled for {} until toggle/reload", model.getClass().getName(), exception);
            return fallback("error");
        }
    }

    private static boolean fallback(String reason) {
        GpuProfiler.count(GpuProfiler.Counter.SRP_BATCH_FALLBACKS, reason);
        return false;
    }

    private static boolean compatibleState() {
        if (GL11.glGetInteger(GL20C.GL_CURRENT_PROGRAM) != 0
                || GL11.glGetInteger(GL11.GL_MATRIX_MODE) != GL11.GL_MODELVIEW
                || DisplayListState.isCompiling()
                || GL11.glGetInteger(GL11.GL_RENDER_MODE) != GL11.GL_RENDER
                || GL11.glIsEnabled(GL14.GL_COLOR_SUM)) return false;
        if (!compatibleTextures()) return false;
        for (int i = 0; i < 6; i++) if (GL11.glIsEnabled(GL11.GL_CLIP_PLANE0 + i)) return false;
        if (GL11.glIsEnabled(GL11.GL_FOG)
                && GL11.glGetInteger(GL14.GL_FOG_COORDINATE_SOURCE) != GL14.GL_FRAGMENT_DEPTH) return false;
        if (!GL11.glIsEnabled(GL11.GL_LIGHTING)) return true;
        if (GL11.glGetInteger(GL11.GL_COLOR_MATERIAL_PARAMETER) != GL11.GL_AMBIENT_AND_DIFFUSE
                || GL11.glGetInteger(GL11.GL_COLOR_MATERIAL_FACE) != GL11.GL_FRONT_AND_BACK
                || GL11.glGetBoolean(GL11.GL_LIGHT_MODEL_TWO_SIDE)) return false;
        for (int i = 2; i < 8; i++) if (GL11.glIsEnabled(GL11.GL_LIGHT0 + i)) return false;
        SCRATCH.clear();
        GL11.glGetMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, SCRATCH);
        if (SCRATCH.get(0) != 0 || SCRATCH.get(1) != 0 || SCRATCH.get(2) != 0) return false;
        SCRATCH.clear();
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, SCRATCH);
        float length = columnLength(0);
        if (!(length > 0) || !Float.isFinite(length)) return false;
        float tolerance = length * 0.00001F;
        if (Math.abs(columnLength(4) - length) > tolerance || Math.abs(columnLength(8) - length) > tolerance) return false;
        for (int a = 0; a < 3; a++) {
            for (int b = a + 1; b < 3; b++) {
                float dot = 0;
                for (int i = 0; i < 3; i++) dot += SCRATCH.get(a * 4 + i) * SCRATCH.get(b * 4 + i);
                if (Math.abs(dot) > tolerance) return false;
            }
        }
        return true;
    }

    private static float columnLength(int offset) {
        float x = SCRATCH.get(offset), y = SCRATCH.get(offset + 1), z = SCRATCH.get(offset + 2);
        return x * x + y * y + z * z;
    }

    private static boolean compatibleTextures() {
        int active = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        int units = GL11.glGetInteger(GL13.GL_MAX_TEXTURE_UNITS);
        try {
            for (int unit = 0; unit < units; unit++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
                boolean textured = GL11.glIsEnabled(GL11.GL_TEXTURE_1D) || GL11.glIsEnabled(GL11.GL_TEXTURE_2D)
                        || GL11.glIsEnabled(0x806F) || GL11.glIsEnabled(GL13.GL_TEXTURE_CUBE_MAP);
                if (!textured) continue;
                if (unit > 2 || GL11.glIsEnabled(GL11.GL_TEXTURE_GEN_S) || GL11.glIsEnabled(GL11.GL_TEXTURE_GEN_T)
                        || GL11.glIsEnabled(GL11.GL_TEXTURE_GEN_R) || GL11.glIsEnabled(GL11.GL_TEXTURE_GEN_Q)) return false;
            }
            return true;
        } finally {
            GL13.glActiveTexture(active);
        }
    }

    private static void ensureProgram() throws IOException {
        if (program != 0) return;
        String source;
        try (InputStream stream = SrpGpuBatch.class.getResourceAsStream("/assets/celeritas/shaders/srp_pose.vsh")) {
            if (stream == null) throw new IOException("Missing SRP pose shader");
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        int shader = GL.glCreateShader(GL20C.GL_VERTEX_SHADER);
        int candidate = 0;
        try {
            GL.glShaderSourceSafe(shader, source);
            GL.glCompileShader(shader);
            if (GL.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS) == 0) {
                throw new IOException(GL.glGetShaderInfoLog(shader, 8192));
            }
            candidate = GL.glCreateProgram();
            GL.glAttachShader(candidate, shader);
            GL.glBindAttribLocation(candidate, 0, "partPosition");
            GL.glBindAttribLocation(candidate, 4, "partNormal");
            GL.glBindAttribLocation(candidate, 5, "partUv");
            GL.glBindAttribLocation(candidate, 6, "partIndex");
            GL.glBindAttribLocation(candidate, 7, "partNormalBasis");
            GL.glLinkProgram(candidate);
            if (GL.glGetProgrami(candidate, GL20C.GL_LINK_STATUS) == 0) {
                throw new IOException(GL.glGetProgramInfoLog(candidate, 8192));
            }
            int block = GL.glGetUniformBlockIndex(candidate, "PartPoses");
            if (block == GL31C.GL_INVALID_INDEX) throw new IOException("Missing pose uniform block");
            GL.glUniformBlockBinding(candidate, block, 0);
            lightingUniform = GL.glGetUniformLocation(candidate, "lightingEnabled");
            lightsUniform = GL.glGetUniformLocation(candidate, "lightMask");
            normalUniform = GL.glGetUniformLocation(candidate, "normalMode");
            rigidUniform = GL.glGetUniformLocation(candidate, "rigidGroups");
            program = candidate;
            candidate = 0;
        } finally {
            GL.glDeleteShader(shader);
            if (candidate != 0) GL.glDeleteProgram(candidate);
        }
    }

    private static final class Part {
        final ModelRenderer model;
        final ModelRenderer[] children;
        final int parent;
        final int revision;
        final Matrix4f pose = new Matrix4f();
        boolean visible;
        boolean dynamic;
        int group;
        int groupParent;
        Matrix4f baked = new Matrix4f();
        Matrix4f prefix = new Matrix4f();
        float[] fixedState;
        boolean fixedVisible;
        boolean bakedVisible;
        boolean prefixVisible = true;
        boolean poseInitialized;
        boolean poseChanged;

        float[] state() {
            return new float[]{model.offsetX, model.offsetY, model.offsetZ,
                    model.rotationPointX, model.rotationPointY, model.rotationPointZ,
                    model.rotateAngleX, model.rotateAngleY, model.rotateAngleZ};
        }

        void rememberState() {
            fixedState[0] = model.offsetX;
            fixedState[1] = model.offsetY;
            fixedState[2] = model.offsetZ;
            fixedState[3] = model.rotationPointX;
            fixedState[4] = model.rotationPointY;
            fixedState[5] = model.rotationPointZ;
            fixedState[6] = model.rotateAngleX;
            fixedState[7] = model.rotateAngleY;
            fixedState[8] = model.rotateAngleZ;
            fixedVisible = model.showModel && !model.isHidden;
        }

        boolean fixedMatches() {
            return fixedVisible == (model.showModel && !model.isHidden)
                    && fixedState[0] == model.offsetX && fixedState[1] == model.offsetY && fixedState[2] == model.offsetZ
                    && fixedState[3] == model.rotationPointX && fixedState[4] == model.rotationPointY && fixedState[5] == model.rotationPointZ
                    && fixedState[6] == model.rotateAngleX && fixedState[7] == model.rotateAngleY && fixedState[8] == model.rotateAngleZ;
        }

        Part(ModelRenderer model, int parent) {
            this.model = model;
            this.parent = parent;
            this.revision = ((SrpModelPart) model).celeritas$getGeometryRevision();
            this.children = model.childModels == null ? new ModelRenderer[0] : model.childModels.toArray(new ModelRenderer[0]);
        }
    }

    private static final class Batch {
        final Part[] parts;
        final ByteBuffer poses = BufferUtils.createByteBuffer(MAX_POSES * 64);
        final FloatBuffer poseFloats = poses.asFloatBuffer();
        Mesh mesh;
        int poseBuffer;
        final boolean rigid = CeleritasVintage.options().advanced.useSrpRigidCache;
        Part[] joints;
        float scale;
        boolean poseDirty = true;
        boolean poseUploaded;
        boolean retainedAllocated;
        boolean retainedPoseCurrent;
        final SrpPoseRing.Binding poseBinding = new SrpPoseRing.Binding();
        final FloatBuffer uploadedPoses = BufferUtils.createFloatBuffer(MAX_POSES * 16);
        int vertexCount;

        Batch(Part[] parts) {
            this.parts = parts;
        }

        static Batch create(ModelRenderer root, float scale) {
            List<Part> parts = new ArrayList<>();
            if (!collect(root, -1, parts, new IdentityHashMap<>())) return null;
            Batch batch = new Batch(parts.toArray(new Part[0]));
            batch.scale = scale;
            if (!batch.rigid && parts.size() > MAX_POSES) return null;
            if (batch.rigid && !batch.group(root)) return null;
            int vertexCount = 0;
            for (Part part : batch.parts) vertexCount += ((SrpModelPart) part.model).celeritas$getGeometry().length / 8;
            if (vertexCount == 0 || vertexCount > 65536) return null;
            int stride = batch.rigid ? 48 : 36;
            ByteBuffer data = BufferUtils.createByteBuffer(vertexCount * stride);
            Vector3f position = new Vector3f(), normal = new Vector3f();
            for (int i = 0; i < batch.parts.length; i++) {
                Part part = batch.parts[i];
                float[] geometry = ((SrpModelPart) part.model).celeritas$getGeometry();
                if (batch.rigid && !part.dynamic && !part.bakedVisible) continue;
                for (int offset = 0; offset < geometry.length; offset += 8) {
                    if (batch.rigid) {
                        part.baked.transformPosition(position.set(geometry[offset], geometry[offset + 1], geometry[offset + 2]));
                        part.baked.transformDirection(normal.set(geometry[offset + 5], geometry[offset + 6], geometry[offset + 7]));
                        data.putFloat(position.x).putFloat(position.y).putFloat(position.z);
                        data.putFloat(geometry[offset + 3]).putFloat(geometry[offset + 4]);
                        data.putFloat(normal.x).putFloat(normal.y).putFloat(normal.z).putFloat(part.group);
                        data.putFloat(part.baked.m20()).putFloat(part.baked.m21()).putFloat(part.baked.m22());
                    } else {
                        for (int j = 0; j < 8; j++) data.putFloat(geometry[offset + j]);
                        data.putFloat(i);
                    }
                }
            }
            data.flip();
            for (int offset = 0; offset < data.remaining(); offset += 4) {
                if (!Float.isFinite(data.getFloat(offset))) return null;
            }
            try {
                batch.mesh = Mesh.acquire(data, stride, batch.rigid);
                batch.poseBuffer = GL.glGenBuffers();
                batch.vertexCount = data.remaining() / stride;
                GpuProfiler.count(GpuProfiler.Counter.SRP_CACHE_BUILDS);
            } catch (RuntimeException exception) {
                batch.delete();
                throw exception;
            }
            return batch;
        }

        static boolean collect(ModelRenderer model, int parent, List<Part> parts, IdentityHashMap<ModelRenderer, Boolean> seen) {
            if (parts.size() >= MAX_MODEL_PARTS || seen.put(model, Boolean.TRUE) != null
                    || model.getClass() != ModelRenderer.class || !((SrpModelPart) model).celeritas$isSrpModelPart()
                    || !((SrpModelPart) model).celeritas$isGeometryCompiled()
                    || ((SrpModelPart) model).celeritas$getGeometry() == null) return false;
            int index = parts.size();
            Part part = new Part(model, parent);
            parts.add(part);
            for (ModelRenderer child : part.children) if (!collect(child, index, parts, seen)) return false;
            return true;
        }

        boolean group(ModelRenderer root) {
            IdentityHashMap<ModelRenderer, Boolean> dynamic;
            try {
                dynamic = SrpModelSupport.dynamicParts(((SrpModelPart) root).celeritas$getModel());
            } catch (IllegalAccessException exception) {
                return false;
            }
            List<Part> groups = new ArrayList<>();
            for (Part part : parts) {
                Part parent = part.parent < 0 ? null : parts[part.parent];
                part.dynamic = parent == null || dynamic.getOrDefault(part.model, true);
                part.fixedState = part.state();
                part.fixedVisible = part.model.showModel && !part.model.isHidden;
                part.bakedVisible = part.fixedVisible;
                if (part.dynamic) {
                    if (groups.size() >= MAX_POSES) return false;
                    part.group = groups.size();
                    part.groupParent = parent == null ? -1 : parent.group;
                    if (parent != null && !parent.dynamic) {
                        part.prefix.set(parent.baked);
                        part.prefixVisible = parent.bakedVisible;
                    }
                    groups.add(part);
                } else {
                    part.group = parent.group;
                    part.bakedVisible &= parent.dynamic || parent.bakedVisible;
                    part.baked.set(parent.baked);
                    compose(part.baked, part.model, scale);
                    if (!part.baked.isFinite()) return false;
                }
            }
            joints = groups.toArray(new Part[0]);
            return true;
        }

        static void compose(Matrix4f pose, ModelRenderer model, float scale) {
            ModelPartPose.compose(pose, model.offsetX, model.offsetY, model.offsetZ,
                    model.rotationPointX, model.rotationPointY, model.rotationPointZ,
                    model.rotateAngleX, model.rotateAngleY, model.rotateAngleZ, scale);
        }

        boolean matches(float scale) {
            if (rigid && this.scale != scale) return false;
            for (Part part : parts) {
                if (rigid && !part.dynamic && !part.fixedMatches()) return false;
                if (!((SrpModelPart) part.model).celeritas$isGeometryCompiled()
                        || ((SrpModelPart) part.model).celeritas$getGeometryRevision() != part.revision) return false;
                List<ModelRenderer> children = part.model.childModels;
                int size = children == null ? 0 : children.size();
                if (size != part.children.length) return false;
                for (int i = 0; i < size; i++) if (children.get(i) != part.children[i]) return false;
            }
            return true;
        }

        boolean updatePoses(float scale) {
            Part[] animated = rigid ? joints : parts;
            poseDirty = !poseUploaded;
            for (int i = 0; i < animated.length; i++) {
                Part part = animated[i];
                ModelRenderer model = part.model;
                int parent = rigid ? part.groupParent : part.parent;
                if (rigid) {
                    part.poseChanged = !part.poseInitialized || !part.fixedMatches()
                            || (parent >= 0 && animated[parent].poseChanged);
                    if (!part.poseChanged) continue;
                }
                part.visible = model.showModel && !model.isHidden && (!rigid || part.prefixVisible)
                        && (parent < 0 || animated[parent].visible);
                if (part.visible) {
                    if (parent < 0) part.pose.identity();
                    else part.pose.set(animated[parent].pose);
                    if (rigid) part.pose.mul(part.prefix);
                    ModelPartPose.compose(part.pose, model.offsetX, model.offsetY, model.offsetZ,
                            model.rotationPointX, model.rotationPointY, model.rotationPointZ,
                            model.rotateAngleX, model.rotateAngleY, model.rotateAngleZ, scale);
                    if (!part.pose.isFinite()) {
                        poseUploaded = false;
                        poseDirty = true;
                        for (Part animatedPart : animated) animatedPart.poseInitialized = false;
                        return false;
                    }
                } else {
                    part.pose.zero();
                }
                GpuProfiler.count(GpuProfiler.Counter.SRP_POSE_MATRICES);
                part.pose.get(i * 16, poseFloats);
                if (rigid) {
                    part.rememberState();
                    part.poseInitialized = true;
                }
                if (rigid && !poseDirty) {
                    for (int j = i * 16; j < (i + 1) * 16; j++) {
                        if (poseFloats.get(j) != uploadedPoses.get(j)) {
                            poseDirty = true;
                            break;
                        }
                    }
                }
            }
            return true;
        }

        void draw(BatchGlState state) {
            if (state != null) {
                drawTracked(state);
                return;
            }
            int oldVao = GL11.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
            int oldUniformBuffer = GL11.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING);
            int oldBinding = GL30C.glGetIntegeri(GL31C.GL_UNIFORM_BUFFER_BINDING, 0);
            long oldStart = oldBinding == 0 ? 0 : GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_START, 0);
            long oldSize = oldBinding == 0 ? 0 : GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_SIZE, 0);
            for (int index = 4; index <= 7; index++) {
                ATTRIBUTES.position((index - 4) * 4);
                GL20C.glGetVertexAttribfv(index, GL20C.GL_CURRENT_VERTEX_ATTRIB, ATTRIBUTES);
            }
            try {
                uploadPoses();
                GL.glUseProgram(program);
                GL.glUniform1i(rigidUniform, rigid ? 1 : 0);
                GL.glUniform1i(lightingUniform, GL11.glIsEnabled(GL11.GL_LIGHTING) ? (GL11.glIsEnabled(GL11.GL_COLOR_MATERIAL) ? 1 : 2) : 0);
                GL.glUniform1i(lightsUniform, (GL11.glIsEnabled(GL11.GL_LIGHT0) ? 1 : 0) | (GL11.glIsEnabled(GL11.GL_LIGHT1) ? 2 : 0));
                GL.glUniform1i(normalUniform, GL11.glIsEnabled(GL11.GL_NORMALIZE) ? 2 : GL11.glIsEnabled(GL12_RESCALE_NORMAL) ? 1 : 0);
                GL.glBindVertexArray(mesh.vao);
                GL.glDrawArrays(GL11.GL_QUADS, 0, vertexCount);
            } finally {
                GL.glBindVertexArray(oldVao);
                GL.glUseProgram(0);
                if (oldBinding != 0 && oldSize > 0) GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, oldBinding, oldStart, oldSize);
                else GL.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, oldBinding);
                GL.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, oldUniformBuffer);
                for (int index = 4; index <= 7; index++) {
                    int offset = (index - 4) * 4;
                    GL20C.glVertexAttrib4f(index, ATTRIBUTES.get(offset), ATTRIBUTES.get(offset + 1), ATTRIBUTES.get(offset + 2), ATTRIBUTES.get(offset + 3));
                }
            }
        }

        void drawTracked(BatchGlState state) {
            BatchGlState.Bindings previous = state.bindings();
            GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
            try {
                uploadPoses();
                GL.glUseProgram(program);
                GL.glUniform1i(rigidUniform, rigid ? 1 : 0);
                GL.glUniform1i(lightingUniform, state.lightingMode());
                GL.glUniform1i(lightsUniform, state.lightMask());
                GL.glUniform1i(normalUniform, state.normalMode());
                GL.glBindVertexArray(mesh.vao);
                GL.glDrawArrays(GL11.GL_QUADS, 0, vertexCount);
            } finally {
                GL.glBindVertexArray(previous.vao);
                GL.glUseProgram(0);
                if (previous.slotBuffer != 0 && previous.slotSize > 0) {
                    GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, previous.slotBuffer, previous.slotStart, previous.slotSize);
                } else {
                    GL.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, previous.slotBuffer);
                }
                GL.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, previous.uniformBuffer);
                GL11.glPopAttrib();
                state.bindingsRestored();
            }
        }

        private void rememberUploadedPose() {
            for (int i = 0; i < joints.length * 16; i++) uploadedPoses.put(i, poseFloats.get(i));
            poseUploaded = true;
        }

        void uploadPoses() {
            if (rigid) {
                int bytes = joints.length * 64;
                if (CeleritasVintage.options().advanced.useRigidPoseRing
                        && CeleritasVintage.options().advanced.useSrpPersistentUploads) {
                    if (!poseDirty && bindPersistent(poseBinding)) {
                        GpuProfiler.count(GpuProfiler.Counter.SRP_POSE_CACHE_HITS);
                        return;
                    }
                    poses.limit(bytes);
                    try {
                        if (uploadPersistent(poses, poseBinding)) {
                            GpuProfiler.add(GpuProfiler.Counter.SRP_POSE_BYTES, bytes);
                            GpuProfiler.count(GpuProfiler.Counter.SRP_PERSISTENT_UPLOADS);
                            rememberUploadedPose();
                            retainedPoseCurrent = false;
                            return;
                        }
                    } finally {
                        poses.clear();
                    }
                }
                poseBinding.clear();
                GL.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, poseBuffer);
                if (!retainedAllocated) {
                    GL15C.glBufferData(GL31C.GL_UNIFORM_BUFFER, MAX_POSES * 64L, GL15C.GL_DYNAMIC_DRAW);
                    retainedAllocated = true;
                }
                if (poseDirty || !retainedPoseCurrent) {
                    poses.limit(bytes);
                    try {
                        GL15C.glBufferSubData(GL31C.GL_UNIFORM_BUFFER, 0, poses);
                        GpuProfiler.add(GpuProfiler.Counter.SRP_POSE_BYTES, bytes);
                        GpuProfiler.count(GpuProfiler.Counter.SRP_LEGACY_UPLOADS);
                        rememberUploadedPose();
                        retainedPoseCurrent = true;
                    } finally {
                        poses.clear();
                    }
                } else {
                    GpuProfiler.count(GpuProfiler.Counter.SRP_POSE_CACHE_HITS);
                }
                GL.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, poseBuffer);
                return;
            }
            GpuProfiler.add(GpuProfiler.Counter.SRP_POSE_BYTES, poses.remaining());
            if (uploadPersistent(poses)) {
                GpuProfiler.count(GpuProfiler.Counter.SRP_PERSISTENT_UPLOADS);
                return;
            }
            GL.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, poseBuffer);
            GL15C.glBufferData(GL31C.GL_UNIFORM_BUFFER, poses, GL15C.GL_STREAM_DRAW);
            GL.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, poseBuffer);
            GpuProfiler.count(GpuProfiler.Counter.SRP_LEGACY_UPLOADS);
        }

        void delete() {
            poseBinding.clear();
            if (mesh != null) mesh.release();
            mesh = null;
            if (poseBuffer != 0) GL.glDeleteBuffers(poseBuffer);
            poseBuffer = 0;
        }
    }

    private static final class Mesh {
        final ByteBuffer data;
        final int stride;
        int vao;
        int vertices;
        int references = 1;

        Mesh(ByteBuffer data, int stride) {
            this.data = data.asReadOnlyBuffer();
            this.stride = stride;
        }

        static Mesh acquire(ByteBuffer data, int stride, boolean share) {
            if (share) {
                for (Mesh mesh : MESHES) {
                    if (mesh.stride == stride && mesh.data.equals(data)) {
                        mesh.references++;
                        GpuProfiler.count(GpuProfiler.Counter.SRP_SHARED_MESH_HITS);
                        return mesh;
                    }
                }
            }
            Mesh mesh = new Mesh(data, stride);
            int oldVao = GL11.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING);
            int oldBuffer = GL11.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
            try {
                mesh.vao = GL.glGenVertexArrays();
                mesh.vertices = GL.glGenBuffers();
                GL.glBindVertexArray(mesh.vao);
                GL.glBindBuffer(GL15C.GL_ARRAY_BUFFER, mesh.vertices);
                GL.glBufferData(GL15C.GL_ARRAY_BUFFER, data, GL15C.GL_STATIC_DRAW);
                GpuProfiler.add(GpuProfiler.Counter.SRP_GEOMETRY_BYTES, data.remaining());
                mesh.attribute(0, 3, 0);
                mesh.attribute(4, 3, 20);
                mesh.attribute(5, 2, 12);
                mesh.attribute(6, 1, 32);
                if (stride == 48) mesh.attribute(7, 3, 36);
                MESHES.add(mesh);
                return mesh;
            } catch (RuntimeException exception) {
                mesh.release();
                throw exception;
            } finally {
                GL.glBindVertexArray(oldVao);
                GL.glBindBuffer(GL15C.GL_ARRAY_BUFFER, oldBuffer);
            }
        }

        void attribute(int index, int size, int offset) {
            GL.glVertexAttribPointer(index, size, GL11.GL_FLOAT, false, stride, offset);
            GL.glEnableVertexAttribArray(index);
        }

        void release() {
            if (--references != 0) return;
            if (vao != 0) GL.glDeleteVertexArrays(vao);
            if (vertices != 0) GL.glDeleteBuffers(vertices);
            MESHES.remove(this);
        }
    }

    private static final int GL12_RESCALE_NORMAL = 0x803A;
}
