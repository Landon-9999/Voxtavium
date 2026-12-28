// SPDX-License-Identifier: LGPL-3.0-only
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import org.lwjgl.system.JNI;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import org.taumc.celeritas.core.rfb.BatchStateTrackingTransformer;
import org.taumc.celeritas.core.rfb.state.BatchGlState;
import org.taumc.celeritas.impl.render.model.SrpPoseRing;
import org.taumc.celeritas.impl.render.terrain.RetainedItemGlint;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarFile;

public final class BatchStateCheck {
    public static int queries;
    public static String lastQuery;
    public static int renderModeQueries;

    public static void countQuery(String site) {
        queries++;
        lastQuery = site;
        if (site.endsWith(":" + GL11.GL_RENDER_MODE)) renderModeQueries++;
    }

    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void error(int expected) {
        int actual = GL11.glGetError();
        require(actual == expected, "GL error " + actual + " != " + expected);
    }

    private static void geometryList(int id, int mode) {
        GL11.glNewList(id, mode);
        GL11.glBegin(GL11.GL_TRIANGLES);
        GL11.glColor4f(0.2F, 0.4F, 0.6F, 1);
        GL11.glNormal3f(0, 0, 1);
        GL11.glVertex3f(0, 0, 0);
        GL11.glVertex3f(0.5F, 0, 0);
        GL11.glVertex3f(0, 0.5F, 0);
        GL11.glEnd();
        GL11.glEndList();
    }

    private static void blockEntityLights(BatchGlState state, int geometry) {
        GL11.glPushAttrib(GL11.GL_LIGHTING_BIT);
        try {
            GL11.glEnable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_LIGHT0);
            GL11.glEnable(GL11.GL_LIGHT1);
            GL11.glEnable(GL11.GL_COLOR_MATERIAL);
            state.setStandardLights(true);
            int before = queries;
            for (int i = 0; i < 1000; i++) {
                GL11.glPushMatrix();
                GL11.glTranslatef(i, 0, 0);
                GL11.glCallList(geometry);
                GL11.glPopMatrix();
                require(state.hasStandardLights(), "Geometry invalidated unchanged lighting");
            }
            require(queries == before, "Warm lighting queried GL");
            GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, new float[]{0, 0, 0, 1});
            require(!state.hasStandardLights(), "Raw light mutation missed");
            state.setStandardLights(true);
            GL11.glLightModelfv(GL11.GL_LIGHT_MODEL_AMBIENT, new float[]{1, 1, 1, 1});
            require(!state.hasStandardLights(), "Ambient mutation missed");
            state.setStandardLights(true);
            GL11.glDisable(GL11.GL_LIGHT1);
            require(!state.hasStandardLights(), "Light disable missed");
            state.setStandardLights(true);
            GL11.glShadeModel(GL11.GL_SMOOTH);
            require(!state.hasStandardLights(), "Shade model mutation missed");
            state.setStandardLights(true);
            GL11.glColorMaterial(GL11.GL_FRONT, GL11.GL_DIFFUSE);
            require(!state.hasStandardLights(), "Color material mutation missed");
            state.setStandardLights(true);
        } finally {
            GL11.glPopAttrib();
        }
        require(!state.hasStandardLights(), "Popped lighting state reused");
        error(GL11.GL_NO_ERROR);
        System.out.println("PASS 1000 geometry draws with reusable lighting; raw lights, ambient, shade, material and attribute changes invalidate");
    }

    private static void shaderAdmission(BatchGlState state) {
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        require(state.shaderModelViewCompatible(), "Initial shader state rejected");
        int before = queries;
        for (int i = 0; i < 10000; i++) {
            GL11.glMatrixMode(GL11.GL_TEXTURE);
            require(!state.shaderModelViewCompatible(), "Texture matrix mode admitted");
            GL11.glMatrixMode(GL11.GL_PROJECTION);
            require(!state.shaderModelViewCompatible(), "Projection matrix mode admitted");
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
            GL11.glPopAttrib();
            require(state.shaderModelViewCompatible(), "Restored model-view rejected");
        }
        require(queries == before, "Shader admission queried unchanged modes " + (queries - before) + " times");
        GL11.glPushAttrib(GL11.GL_TRANSFORM_BIT);
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        require(!state.shaderModelViewCompatible(), "Temporary texture matrix mode admitted");
        GL11.glPopAttrib();
        require(state.shaderModelViewCompatible(), "Transform attribute restoration missed");
        GL11.glMatrixMode(-1);
        error(GL11.GL_INVALID_ENUM);
        require(state.shaderModelViewCompatible(), "Invalid matrix enum poisoned state");
        GL11.glSelectBuffer(org.lwjgl.BufferUtils.createIntBuffer(16));
        GL11.glRenderMode(GL11.GL_SELECT);
        require(!state.shaderModelViewCompatible(), "Selection mode admitted");
        GL11.glRenderMode(GL11.GL_RENDER);
        require(state.shaderModelViewCompatible(), "Render mode restoration missed");
        int list = GL11.glGenLists(1);
        GL11.glNewList(list, GL11.GL_COMPILE);
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        require(!state.shaderModelViewCompatible(), "Compiling list admitted");
        GL11.glEndList();
        require(state.shaderModelViewCompatible(), "Compiled matrix change executed too early");
        GL11.glCallList(list);
        require(!state.shaderModelViewCompatible(), "Display-list matrix change missed");
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        require(state.shaderModelViewCompatible(), "Recovery after matrix list failed");
        GL11.glDeleteLists(list, 1);
        list = GL11.glGenLists(1);
        GL11.glNewList(list, GL11.GL_COMPILE);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEndList();
        require(state.shaderModelViewCompatible(), "Unknown-list test warmup");
        int renderQueriesBefore = renderModeQueries;
        for (int i = 0; i < 1000; i++) {
            GL11.glCallList(list);
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            GL11.glPopAttrib();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            require(state.shaderModelViewCompatible(), "Unknown list changed render mode");
        }
        require(renderModeQueries == renderQueriesBefore, "Unrelated invalidation queried render mode");
        GL11.glNewList(list, GL11.GL_COMPILE);
        GL11.glRenderMode(GL11.GL_SELECT);
        GL11.glEndList();
        require(!state.shaderModelViewCompatible(), "Immediate render mode inside compilation missed");
        GL11.glRenderMode(GL11.GL_RENDER);
        require(state.shaderModelViewCompatible(), "Render restoration after compilation missed");
        renderQueriesBefore = renderModeQueries;
        GL11.glCallList(list);
        require(state.shaderModelViewCompatible(), "Render mode was incorrectly recorded in list");
        require(renderModeQueries == renderQueriesBefore, "List replay queried unrecorded render mode");
        GL11.glRenderMode(-1);
        error(GL11.GL_INVALID_ENUM);
        require(state.shaderModelViewCompatible(), "Invalid render mode poisoned cache");
        GL11.glDeleteLists(list, 1);
        error(GL11.GL_NO_ERROR);
        System.out.println("PASS shader admission: 10000 mode cycles; 1000 unknown-list cycles without render-mode queries; immediate mode changes during compilation");
    }

    private static void bindings(BatchGlState state, int expectedQueries) {
        int before = queries;
        BatchGlState.Bindings value = state.bindings();
        require(queries - before == expectedQueries, "Binding query count " + (queries - before)
                + " != " + expectedQueries + "; last=" + lastQuery);
        require(value.vao == GL11.glGetInteger(GL30C.GL_VERTEX_ARRAY_BINDING), "Stale VAO");
        require(value.uniformBuffer == GL11.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING), "Stale generic UBO");
        require(value.slotBuffer == GL30C.glGetIntegeri(GL31C.GL_UNIFORM_BUFFER_BINDING, 0), "Stale indexed UBO");
        if (value.slotBuffer != 0) {
            require(value.slotStart == GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_START, 0), "Stale UBO offset");
            require(value.slotSize == GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_SIZE, 0), "Stale UBO size");
        }
    }

    private static void retainedGlint(BatchGlState state) {
        int previous = state.vertexArrayBinding();
        int vao = GL30.glGenVertexArrays();
        RetainedItemGlint mesh = new RetainedItemGlint(new int[28]);
        try {
            for (int caller : new int[]{0, vao}) {
                GL30.glBindVertexArray(caller);
                int before = queries;
                mesh.draw();
                require(queries - before == (caller == 0 ? 0 : 1), "Glint VAO refresh query count");
                require(state.vertexArrayBinding() == caller, "Glint lost tracked caller VAO");
                require(GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING) == caller, "Glint lost actual caller VAO");
                state.bindings();
                before = queries;
                for (int draw = 0; draw < 1000; draw++) {
                    mesh.draw();
                    state.bindings();
                }
                require(queries == before, "Warm glint draws queried bindings");
                require(GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING) == caller, "Repeated glint lost caller VAO");
            }
            error(GL11.GL_NO_ERROR);
        } finally {
            GL30.glBindVertexArray(previous);
            mesh.delete();
            GL30.glDeleteVertexArrays(vao);
        }
        System.out.println("PASS 2000 retained glint draws: zero warm binding queries, zero/nonzero caller VAO restoration");
    }

    private static void mixedBuffers(BatchGlState state) {
        int buffer = GL15C.glGenBuffers(), other = GL15C.glGenBuffers();
        int vao = GL30C.glGenVertexArrays();
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, other);
        GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, 16384, GL15C.GL_STREAM_DRAW);
        require(state.compatible(), "Mixed-buffer warmup");
        state.bindings();
        int before = queries;
        for (int i = 0; i < 10000; i++) {
            GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, 16384, GL15C.GL_STREAM_DRAW);
            GL30C.glBindBufferBase(GL43C.GL_SHADER_STORAGE_BUFFER, 0, other);
            require(state.compatible(), "Buffer upload invalidated compatibility");
            state.bindings();
        }
        require(queries == before, "Unrelated uploads queried state " + (queries - before) + " times");
        System.out.println("PASS 10000 interleaved VBO uploads and SSBO binds: zero synchronous state queries");
        GL30C.glBindVertexArray(vao);
        bindings(state, 1);
        GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, buffer);
        bindings(state, 1);
        GL15C.glBufferData(GL31C.GL_UNIFORM_BUFFER, 16384, GL15C.GL_STREAM_DRAW);
        bindings(state, 0);
        GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 1, buffer);
        bindings(state, 1);
        GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, buffer, 256, 512);
        bindings(state, 4);
        GL45C.glNamedBufferData(other, 32768, GL15C.GL_STREAM_DRAW);
        bindings(state, 0);
        GL45C.glNamedBufferData(buffer, 32768, GL15C.GL_STREAM_DRAW);
        bindings(state, 3);
        GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, other);
        bindings(state, 1);
        GL15C.glBufferData(GL31C.GL_UNIFORM_BUFFER, 16384, GL15C.GL_STREAM_DRAW);
        bindings(state, 0);
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, buffer);
        GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, 65536, GL15C.GL_STREAM_DRAW);
        bindings(state, 3);
        GL44C.glBindBuffersBase(GL31C.GL_UNIFORM_BUFFER, 1, new int[]{other});
        bindings(state, 0);
        GL44C.glBindBuffersBase(GL31C.GL_UNIFORM_BUFFER, 0, new int[]{buffer});
        bindings(state, 3);
        GL44C.glBindBuffersRange(GL31C.GL_UNIFORM_BUFFER, 0, new int[]{buffer},
                org.lwjgl.BufferUtils.createPointerBuffer(1).put(0, 256),
                org.lwjgl.BufferUtils.createPointerBuffer(1).put(0, 1024));
        bindings(state, 3);
        GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, buffer, -1, 512);
        bindings(state, 4);
        error(GL11.GL_INVALID_VALUE);
        GL30C.glBindVertexArray(-1);
        bindings(state, 1);
        error(GL11.GL_INVALID_OPERATION);
        GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, buffer);
        bindings(state, 4);
        GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, 32768, GL15C.GL_STREAM_DRAW);
        bindings(state, 3);
        GL15C.glDeleteBuffers(buffer);
        bindings(state, 2);
        GL15C.glDeleteBuffers(other);
        bindings(state, 2);
        GL30C.glDeleteVertexArrays(vao);
        bindings(state, 1);
        int storage = GL15C.glGenBuffers();
        GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, storage);
        GL44C.glBufferStorage(GL15C.GL_ARRAY_BUFFER, 1024, 0);
        bindings(state, 0);
        GL15C.glDeleteBuffers(storage);
        bindings(state, 2);
        storage = GL45C.glCreateBuffers();
        GL45C.glNamedBufferStorage(storage, 1024, 0);
        bindings(state, 0);
        GL15C.glDeleteBuffers(storage);
        bindings(state, 2);
        error(GL11.GL_NO_ERROR);
        System.out.println("PASS isolated VAO/UBO invalidation, indexed bindings, storage aliases, errors and deletion");
    }

    private static void vaoRoundTrips(BatchGlState state) {
        int vao = GL30C.glGenVertexArrays(), other = GL30C.glGenVertexArrays();
        GL30C.glBindVertexArray(0);
        require(state.compatible(), "VAO round-trip warmup");
        state.bindings();
        int before = queries;
        for (int i = 0; i < 10000; i++) {
            GL30C.glBindVertexArray(vao);
            GL30C.glBindVertexArray(0);
            require(state.bindings().vao == 0 && state.compatible(), "Default VAO restoration");
        }
        require(queries == before, "VAO round trips queried GL " + (queries - before) + " times");
        GL30C.glBindVertexArray(vao);
        bindings(state, 1);
        GL30C.glBindVertexArray(0);
        bindings(state, 0);
        GL30C.glBindVertexArray(-1);
        bindings(state, 1);
        error(GL11.GL_INVALID_OPERATION);
        GL30C.glBindVertexArray(vao);
        bindings(state, 1);
        GL30C.glBindVertexArray(other);
        GL11.glBegin(GL11.GL_POINTS);
        GL30C.glBindVertexArray(0);
        GL11.glEnd();
        bindings(state, 1);
        require(state.bindings().vao == other, "Illegal bind-zero inside begin/end changed cached VAO");
        error(GL11.GL_INVALID_OPERATION);
        GL30C.glBindVertexArray(0);
        bindings(state, 0);
        GL30C.glDeleteVertexArrays(new int[]{vao, other});
        bindings(state, 1);
        error(GL11.GL_NO_ERROR);
        System.out.println("PASS 10000 terrain VAO round trips: zero synchronous queries; nonzero and illegal binds validated");
    }

    private static int shader(int kind, String source) {
        int shader = GL20C.glCreateShader(kind);
        GL20C.glShaderSource(shader, source);
        GL20C.glCompileShader(shader);
        require(GL20C.glGetShaderi(shader, GL20C.GL_COMPILE_STATUS) != 0, GL20C.glGetShaderInfoLog(shader));
        return shader;
    }

    private static void poseUploads(BatchGlState state) {
        int buffer = GL15C.glGenBuffers();
        GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, buffer);
        state.bindings();
        var data = org.lwjgl.BufferUtils.createByteBuffer(16416);
        var actual = org.lwjgl.BufferUtils.createByteBuffer(16384);
        for (int size : new int[]{0, 1, 4095, 4096, 4097, 8192, 16384}) {
            data.clear();
            for (int i = 0; i < data.capacity(); i++) data.put(i, (byte) (i * 37 + size));
            data.position(17).limit(17 + size);
            GL15C.glBufferData(GL31C.GL_UNIFORM_BUFFER, data, GL15C.GL_STREAM_DRAW);
            require(data.position() == 17 && data.limit() == 17 + size, "Upload changed source bounds");
            require(GL15C.glGetBufferParameteri(GL31C.GL_UNIFORM_BUFFER, GL15C.GL_BUFFER_SIZE) == size, "Upload size");
            if (size != 0) {
                actual.clear().limit(size);
                GL15C.glGetBufferSubData(GL31C.GL_UNIFORM_BUFFER, 0, actual);
                for (int i = 0; i < size; i++) require(actual.get(i) == data.get(17 + i), "Upload byte mismatch " + i);
            }
            bindings(state, 0);
        }
        int vertex = shader(GL20C.GL_VERTEX_SHADER, "#version 150 compatibility\nlayout(std140) uniform PartPoses { mat4 poses[256]; }; out vec4 shade; void main() { gl_Position = gl_Vertex; shade = vec4(poses[0][0][0], poses[64][0][0], poses[128][0][0], poses[255][3][3]); }");
        int fragment = shader(GL20C.GL_FRAGMENT_SHADER, "#version 150 compatibility\nin vec4 shade; out vec4 color; void main() { color = shade; }");
        int program = GL20C.glCreateProgram();
        GL20C.glAttachShader(program, vertex);
        GL20C.glAttachShader(program, fragment);
        GL20C.glLinkProgram(program);
        require(GL20C.glGetProgrami(program, GL20C.GL_LINK_STATUS) != 0, GL20C.glGetProgramInfoLog(program));
        GL31C.glUniformBlockBinding(program, GL31C.glGetUniformBlockIndex(program, "PartPoses"), 0);
        GL20C.glUseProgram(program);
        GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, buffer);
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        for (int cap : new int[]{GL11.GL_BLEND, GL11.GL_DEPTH_TEST, GL11.GL_SCISSOR_TEST, GL11.GL_ALPHA_TEST, GL11.GL_DITHER, GL30C.GL_FRAMEBUFFER_SRGB}) GL11.glDisable(cap);
        var pixels = org.lwjgl.BufferUtils.createByteBuffer(32 * 32 * 4);
        data.clear().limit(16384);
        for (int i = 0; i < 16384; i++) data.put(i, (byte) 0);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        for (int draw = 0; draw < 256; draw++) {
            data.putFloat(0, (draw & 15) / 15.0F);
            data.putFloat(4096, (draw >> 4) / 15.0F);
            data.putFloat(8192, draw & 1);
            data.putFloat(16380, 1);
            GL15C.glBufferData(GL31C.GL_UNIFORM_BUFFER, data, GL15C.GL_STREAM_DRAW);
            GL11.glViewport((draw & 15) * 2, (draw >> 4) * 2, 2, 2);
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glVertex2f(-1, -1);
            GL11.glVertex2f(1, -1);
            GL11.glVertex2f(1, 1);
            GL11.glVertex2f(-1, 1);
            GL11.glEnd();
        }
        GL11.glReadPixels(0, 0, 32, 32, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        for (int draw = 0; draw < 256; draw++) {
            int offset = ((draw >> 4) * 2 * 32 + (draw & 15) * 2) * 4;
            require(Math.abs(Byte.toUnsignedInt(pixels.get(offset)) - (draw & 15) * 17) <= 1
                    && Math.abs(Byte.toUnsignedInt(pixels.get(offset + 1)) - (draw >> 4) * 17) <= 1
                    && Byte.toUnsignedInt(pixels.get(offset + 2)) == (draw & 1) * 255
                    && Byte.toUnsignedInt(pixels.get(offset + 3)) == 255, "Queued pose draw mismatch " + draw);
        }
        persistentPoseUploads(state, buffer);
        GL11.glPopAttrib();
        GL20C.glUseProgram(0);
        GL20C.glDeleteProgram(program);
        GL20C.glDeleteShader(vertex);
        GL20C.glDeleteShader(fragment);
        GL15C.glDeleteBuffers(buffer);
        require(state.compatible(), "Pose upload state recovery");
        state.bindings();
        error(GL11.GL_NO_ERROR);
        System.out.println("PASS full upload bytes and source bounds; 256 queued draws");
    }

    private static void persistentPoseUploads(BatchGlState state, int legacyBuffer) {
        require(SrpPoseRing.supported(), "Persistent storage fixture requires ARB_buffer_storage");
        frameCompletionResults();
        posePageRetirement();
        var data = org.lwjgl.BufferUtils.createByteBuffer(16416);
        var pixels = org.lwjgl.BufferUtils.createByteBuffer(32 * 32 * 4);
        int start = 16;
        data.position(start).limit(start + 16384);
        GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, legacyBuffer, 256, 512);
        int initialBinding = GL11.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING);
        SrpPoseRing ring = new SrpPoseRing(16384);
        require(GL11.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING) == initialBinding, "Ring creation changed generic UBO");
        int ringBuffer = 0;
        int persistent = 0;
        long[] frameFences = new long[20];
        int retired = 0;
        long completed = 0;
        try {
            for (int frame = 0; frame < 20; frame++) {
                int renderAhead = frame < 8 ? 3 : frame < 14 ? 0 : 8;
                while (frame - retired > renderAhead) {
                    long fence = frameFences[retired];
                    int status = GL32C.glClientWaitSync(fence, GL32C.GL_SYNC_FLUSH_COMMANDS_BIT, Long.MAX_VALUE);
                    require(status == GL32C.GL_ALREADY_SIGNALED || status == GL32C.GL_CONDITION_SATISFIED, "Frame fence failed");
                    GL32C.glDeleteSync(fence);
                    frameFences[retired++] = 0;
                    completed = retired;
                }
                ring.beginFrame(frame + 1, completed);
                GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
                state.bindings();
                for (int draw = 0; draw < 256; draw++) {
                    data.putFloat(start, (draw & 15) / 15.0F);
                    data.putFloat(start + 4096, (draw >> 4) / 15.0F);
                    data.putFloat(start + 8192, (draw + frame) & 1);
                    data.putFloat(start + 16380, 1);
                    int before = queries;
                    BatchGlState.Bindings previous = state.bindings();
                    require(queries == before, "Ring draw queried saved bindings");
                    try {
                        boolean uploaded = (frame & 1) == 0 || (draw & 1) == 0;
                        uploaded = uploaded && ring.uploadAndBind(data);
                        if (uploaded) {
                            persistent++;
                            if (ringBuffer == 0) {
                                ringBuffer = GL30C.glGetIntegeri(GL31C.GL_UNIFORM_BUFFER_BINDING, 0);
                                require(GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_SIZE, 0) == 16384, "Ring range size");
                            }
                        } else {
                            GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, legacyBuffer);
                            GL15C.glBufferData(GL31C.GL_UNIFORM_BUFFER, data, GL15C.GL_STREAM_DRAW);
                            GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, legacyBuffer);
                        }
                        require(data.position() == start && data.limit() == start + 16384, "Ring changed source bounds");
                        GL11.glViewport((draw & 15) * 2, (draw >> 4) * 2, 2, 2);
                        GL11.glBegin(GL11.GL_QUADS);
                        GL11.glVertex2f(-1, -1);
                        GL11.glVertex2f(1, -1);
                        GL11.glVertex2f(1, 1);
                        GL11.glVertex2f(-1, 1);
                        GL11.glEnd();
                    } finally {
                        GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, previous.slotBuffer, previous.slotStart, previous.slotSize);
                        GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, previous.uniformBuffer);
                        state.bindingsRestored();
                    }
                }
                ring.endFrame();
                frameFences[frame] = GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                require(frameFences[frame] != 0, "Frame fence creation failed");
                if (frame == 9) {
                    ring.close();
                    ring.close();
                    require(!GL15C.glIsBuffer(ringBuffer), "Ring buffer survived deletion");
                    ring = new SrpPoseRing(16384);
                    ringBuffer = 0;
                }
                GL11.glReadPixels(0, 0, 32, 32, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
                for (int draw = 0; draw < 256; draw++) {
                    int offset = ((draw >> 4) * 2 * 32 + (draw & 15) * 2) * 4;
                    require(Math.abs(Byte.toUnsignedInt(pixels.get(offset)) - (draw & 15) * 17) <= 1
                            && Math.abs(Byte.toUnsignedInt(pixels.get(offset + 1)) - (draw >> 4) * 17) <= 1
                            && Byte.toUnsignedInt(pixels.get(offset + 2)) == ((draw + frame) & 1) * 255
                            && Byte.toUnsignedInt(pixels.get(offset + 3)) == 255, "Persistent pose mismatch " + frame + ":" + draw);
                }
                bindings(state, frame == 9 ? 4 : 0);
                error(GL11.GL_NO_ERROR);
            }
            require(persistent > 512, "Ring did not exercise reuse");
        } finally {
            ring.close();
            for (long fence : frameFences) if (fence != 0) GL32C.glDeleteSync(fence);
        }
        System.out.println("PASS 5120 queued shared-frame/mixed pose draws: render-ahead changes, wraparound, restoration and recreation; " + persistent + " persistent uploads");
    }

    private static void posePageRetirement() {
        var data = org.lwjgl.BufferUtils.createByteBuffer(16384);
        int previous = GL11.glGetInteger(GL31C.GL_UNIFORM_BUFFER_BINDING);
        int binding = GL30C.glGetIntegeri(GL31C.GL_UNIFORM_BUFFER_BINDING, 0);
        long start = binding == 0 ? 0 : GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_START, 0);
        long size = binding == 0 ? 0 : GL32C.glGetInteger64i(GL31C.GL_UNIFORM_BUFFER_SIZE, 0);
        try (SrpPoseRing ring = new SrpPoseRing(16384)) {
            require(!ring.uploadAndBind(data), "Upload before a frame was accepted");
            ring.beginFrame(1, 0);
            int count = 0;
            while (ring.uploadAndBind(data)) require(++count <= 512, "Unretired page was reused");
            require(count > 0 && count % 8 == 0, "Invalid bounded ring capacity");
            require(!ring.uploadAndBind(data), "Exhaustion did not persist");
            ring.endFrame();
            require(!ring.uploadAndBind(data), "Upload after frame fence boundary was accepted");
            GL11.glFinish();
            ring.beginFrame(2, 0);
            require(!ring.uploadAndBind(data), "Page reused without completion notification");
            ring.endFrame();
            ring.beginFrame(3, 1);
            int reused = 0;
            while (ring.uploadAndBind(data)) require(++reused <= count, "Current frame was overwritten");
            require(reused == count, "Completed pages were not reclaimed");
            for (long[] invalid : new long[][]{{3, 1}, {4, 0}, {4, 4}}) {
                boolean rejected = false;
                try {
                    ring.beginFrame(invalid[0], invalid[1]);
                } catch (IllegalArgumentException expected) {
                    rejected = true;
                }
                require(rejected, "Invalid frame sequence accepted");
            }
        } finally {
            if (binding != 0 && size > 0) GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, binding, start, size);
            else GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, binding);
            GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, previous);
        }
        error(GL11.GL_NO_ERROR);
        System.out.println("PASS bounded exhaustion, withheld completion, page retirement and invalid frame IDs");
    }

    public static final class FenceStub {
        public static int status;
        public static int deleted;
        public static boolean fail;

        public static int glClientWaitSync(long fence, int flags, long timeout) {
            require(fence == 17 && flags == GL32C.GL_SYNC_FLUSH_COMMANDS_BIT && timeout == Long.MAX_VALUE, "Frame wait contract changed");
            if (fail) throw new IllegalStateException("fixture wait failure");
            return status;
        }

        public static void glDeleteSync(long fence) {
            require(fence == 17, "Wrong fence deleted");
            deleted++;
        }
    }

    private static void frameCompletionResults() {
        try (var stream = SrpPoseRing.class.getClassLoader().getResourceAsStream("org/taumc/celeritas/CeleritasVintage.class")) {
            require(stream != null, "Missing packaged fence helper");
            ClassNode source = new ClassNode();
            new ClassReader(stream).accept(source, 0);
            MethodNode method = source.methods.stream().filter(m -> m.name.equals("waitForGpuFenceCompletion")).findFirst().orElseThrow();
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals("org/lwjgl/opengl/GL32C")) {
                    call.owner = Type.getInternalName(FenceStub.class);
                }
            }
            ClassNode fixture = new ClassNode();
            fixture.version = source.version;
            fixture.access = org.objectweb.asm.Opcodes.ACC_PUBLIC;
            fixture.name = "FrameCompletionFixture";
            fixture.superName = "java/lang/Object";
            fixture.methods.add(method);
            var writer = new org.objectweb.asm.ClassWriter(0);
            fixture.accept(writer);
            byte[] bytes = writer.toByteArray();
            Class<?> type = new ClassLoader(BatchStateCheck.class.getClassLoader()) {
                Class<?> define() { return defineClass("FrameCompletionFixture", bytes, 0, bytes.length); }
            }.define();
            var wait = type.getMethod("waitForGpuFenceCompletion", long.class);
            for (int status : new int[]{GL32C.GL_ALREADY_SIGNALED, GL32C.GL_CONDITION_SATISFIED, GL32C.GL_TIMEOUT_EXPIRED, GL32C.GL_WAIT_FAILED, 0}) {
                FenceStub.status = status;
                FenceStub.deleted = 0;
                boolean completed = (boolean) wait.invoke(null, 17L);
                require(completed == (status == GL32C.GL_ALREADY_SIGNALED || status == GL32C.GL_CONDITION_SATISFIED), "Unsafe completion result");
                require(FenceStub.deleted == 1, "Fence was not deleted exactly once");
            }
            FenceStub.fail = true;
            FenceStub.deleted = 0;
            boolean threw = false;
            try {
                wait.invoke(null, 17L);
            } catch (java.lang.reflect.InvocationTargetException exception) {
                threw = exception.getCause() instanceof IllegalStateException;
            } finally {
                FenceStub.fail = false;
            }
            require(threw && FenceStub.deleted == 1, "Exceptional frame wait cleanup failed");
        } catch (ReflectiveOperationException | java.io.IOException exception) {
            throw new AssertionError(exception);
        }
        System.out.println("PASS packaged frame wait: success, timeout, failure, unknown status and exception cleanup");
    }

    private static int mixedLists(BatchGlState state) {
        int list = GL11.glGenLists(4);
        geometryList(list, GL11.GL_COMPILE);
        geometryList(list + 1, GL11.GL_COMPILE_AND_EXECUTE);
        require(state.compatible(), "Mixed-list warmup rejected");
        state.bindings();
        int before = queries;
        for (int i = 0; i < 10000; i++) {
            GL11.glCallList(list);
            GL11.glCallList(list + 1);
            require(state.compatible(), "Geometry list invalidated compatibility");
            state.bindings();
        }
        require(queries == before, "Mixed-list reads queried GL " + (queries - before) + " times; last=" + lastQuery);
        float[] color = new float[4];
        GL11.glGetFloatv(GL11.GL_CURRENT_COLOR, color);
        require(color[0] == 0.2F && color[1] == 0.4F && color[2] == 0.6F, "Certified list did not execute");
        System.out.println("PASS 10000 mixed-list guards: 20000 geometry-list calls, zero synchronous state queries");
        GL11.glNewList(list + 2, GL11.GL_COMPILE);
        GL11.glCallList(list);
        GL11.glEndList();
        require(state.compatible(), "Nested-list warmup");
        before = queries;
        GL11.glCallList(list + 2);
        require(state.compatible() && queries > before, "Nested list incorrectly certified");
        GL11.glNewList(list, GL11.GL_COMPILE);
        GL11.glEnable(GL11.GL_CLIP_PLANE0);
        GL11.glEndList();
        require(state.compatible(), "Recompile warmup");
        GL11.glCallList(list);
        require(!state.compatible(), "State-changing recompile retained geometry certification");
        GL11.glDisable(GL11.GL_CLIP_PLANE0);
        geometryList(list, GL11.GL_COMPILE);
        require(state.compatible(), "Unknown replacement warmup");
        before = queries;
        GL11.glCallList(list);
        require(state.compatible() && queries > before, "Unknown previous contents were trusted after replacement");
        GL11.glDeleteLists(list, 1);
        geometryList(list, GL11.GL_COMPILE);
        GL11.glNewList(list + 3, GL11.GL_COMPILE);
        GL11.glBegin(GL11.GL_POINTS);
        GL11.glMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, new float[]{1, 0, 0, 1});
        GL11.glVertex3f(0, 0, 0);
        GL11.glEnd();
        GL11.glEndList();
        require(state.compatible(), "Material-list warmup");
        GL11.glCallList(list + 3);
        require(!state.compatible(), "Material command inside begin/end incorrectly certified");
        GL11.glMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, new float[]{0, 0, 0, 1});
        GL11.glDeleteLists(list + 1, 1);
        require(state.compatible(), "Deletion warmup");
        before = queries;
        GL11.glCallList(list + 1);
        require(state.compatible() && queries > before, "Deleted list retained certification");
        GL11.glNewList(list + 1, GL11.GL_COMPILE);
        GL11.glNewList(list + 2, GL11.GL_COMPILE);
        GL11.glEndList();
        error(GL11.GL_INVALID_OPERATION);
        require(state.compatible(), "Invalid nested compilation recovery");
        before = queries;
        GL11.glCallList(list + 1);
        require(state.compatible() && queries > before, "Invalid nested compilation was certified");
        int matrixList = GL11.glGenLists(1);
        GL11.glNewList(matrixList, GL11.GL_COMPILE);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glEndList();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        require(state.compatible(), "Matrix-list warmup");
        GL11.glCallList(matrixList);
        require(!state.compatible(), "Display-list matrix-mode change bypassed the live guard");
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glDeleteLists(matrixList, 1);
        error(GL11.GL_NO_ERROR);
        return list;
    }

    private static void linkage() throws Exception {
        Set<String> methods = new HashSet<>(), fields = new HashSet<>();
        for (var method : JNI.class.getDeclaredMethods()) methods.add(method.getName() + Type.getMethodDescriptor(method));
        for (var field : GLCapabilities.class.getDeclaredFields()) fields.add(field.getName());
        int changed = 0;
        try (JarFile jar = new JarFile(Path.of(GL11.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toFile())) {
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (!entry.getName().startsWith("org/lwjgl/opengl/") || !entry.getName().endsWith(".class")) continue;
                ClassNode node = new ClassNode();
                new ClassReader(jar.getInputStream(entry)).accept(node, 0);
                if (!BatchStateTrackingTransformer.transform(node)) continue;
                changed++;
                for (MethodNode method : node.methods) {
                    for (AbstractInsnNode instruction : method.instructions) {
                        if (instruction instanceof MethodInsnNode call && call.owner.equals("org/lwjgl/system/JNI")) {
                            require(methods.contains(call.name + call.desc), node.name + "." + method.name + " missing JNI " + call.name + call.desc);
                        }
                        if (instruction instanceof FieldInsnNode field && field.owner.equals("org/lwjgl/opengl/GLCapabilities")) {
                            require(fields.contains(field.name), "Missing capability " + field.name);
                        }
                    }
                }
                Class.forName(node.name.replace('/', '.'), false, BatchStateCheck.class.getClassLoader());
            }
        }
        System.out.println("PASS generated JNI linkage and class verification: " + changed + " GL classes");
    }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length > 0 && arguments[0].equals("disabled")) {
            require(BatchGlState.current() == null, "Disabled tracking still active");
            System.out.println("PASS broad state tracking opt-out");
            return;
        }
        linkage();
        boolean headless = Boolean.getBoolean("celeritas.test.headless");
        GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, headless ? GLFW.GLFW_PLATFORM_NULL : GLFW.GLFW_PLATFORM_X11);
        require(GLFW.glfwInit(), "GLFW initialization");
        if (headless) GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_EGL_CONTEXT_API);
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long first = GLFW.glfwCreateWindow(32, 32, "batch-state-check", 0, 0);
        long second = GLFW.glfwCreateWindow(32, 32, "batch-state-check-2", 0, first);
        require(first != 0 && second != 0, "Context creation");
        try {
            GLFW.glfwMakeContextCurrent(first);
            GLCapabilities caps = GL.createCapabilities();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            GL11.glLoadIdentity();
            int earlyList = GL11.glGenLists(1);
            geometryList(earlyList, GL11.GL_COMPILE);
            require(GLCapabilities.class.getField("celeritas$batchState").get(caps) != null, "List creation did not initialize tracking");
            BatchGlState state = BatchGlState.current();
            require(state != null, "Batch tracking did not activate");
            shaderAdmission(state);
            blockEntityLights(state, earlyList);
            require(state.compatible(), "Initial state incompatible");
            state.bindings();
            require(queries > 0, "Query counter did not activate");
            int before = queries;
            GL11.glCallList(earlyList);
            require(state.compatible() && queries == before, "Early model list was not classified");
            for (int i = 0; i < 10000; i++) {
                GL11.glEnable(GL11.GL_LIGHTING);
                GL11.glDisable(GL11.GL_LIGHTING);
                GL13.glActiveTexture(GL13.GL_TEXTURE1);
                GL11C.glEnable(GL11.GL_TEXTURE_2D);
                GL11C.glDisable(GL11.GL_TEXTURE_2D);
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
                GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
                GL11.glPopAttrib();
                require(state.compatible(), "Warm state incompatible");
                state.bindings();
            }
            require(queries == before, "Warm reads queried GL " + (queries - before) + " times; last=" + lastQuery);
            System.out.println("PASS 10000 warm guards and binding snapshots: zero synchronous state queries");
            error(GL11.GL_NO_ERROR);
            retainedGlint(state);
            GL11.class.getMethod("glEnable", int.class).invoke(null, GL11.GL_CLIP_PLANE0);
            require(!state.compatible(), "Reflection enable missed");
            GL11.glDisable(GL11.GL_CLIP_PLANE0);
            GL13.glActiveTexture(GL13.GL_TEXTURE3);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            require(!state.compatible(), "Fourth texture missed");
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_TEXTURE_GEN_S);
            require(!state.compatible(), "Texgen missed");
            GL11.glDisable(GL11.GL_TEXTURE_GEN_S);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_FOG);
            GL11.glFogi(GL14.GL_FOG_COORDINATE_SOURCE, GL14.GL_FOG_COORDINATE);
            require(!state.compatible(), "Fog source missed");
            GL11.glFogf(GL14.GL_FOG_COORDINATE_SOURCE, GL14.GL_FRAGMENT_DEPTH);
            require(state.compatible(), "Fog restore missed");
            error(GL11.GL_NO_ERROR);
            GL11.glEnable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_COLOR_MATERIAL);
            GL11.glColorMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_AMBIENT_AND_DIFFUSE);
            GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_POSITION, new float[]{0, 1, 0, 0});
            GL11.glLightfv(GL11.GL_LIGHT1, GL11.GL_POSITION, new float[]{0, -1, 0, 0});
            require(state.compatible(), "Standard lighting rejected");
            int materialQueries = queries;
            for (int repeat = 0; repeat < 200; repeat++) {
                GL11.glColorMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_AMBIENT_AND_DIFFUSE);
                require(state.compatible(), "Repeated material setting rejected");
            }
            require(queries == materialQueries, "Repeated material settings triggered readback");
            GL11.glColorMaterial(GL11.GL_FRONT, GL11.GL_AMBIENT);
            require(!state.compatible(), "Changed material settings missed");
            GL11.glColorMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_AMBIENT_AND_DIFFUSE);
            require(state.compatible(), "Material setting restoration missed");
            System.out.println("PASS redundant material settings avoid readback; actual changes invalidate");
            int modeQueries = queries;
            for (int transition = 0; transition < 200; transition++) {
                GL11.glColorMaterial(GL11.GL_FRONT, GL11.GL_AMBIENT);
                require(!state.compatible(), "Fog material mode admitted");
                GL11.glColorMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_AMBIENT_AND_DIFFUSE);
                require(state.compatible(), "Fog material restoration rejected");
            }
            require(queries == modeQueries, "Material transitions triggered readback");
            GL11.glColorMaterial(-1, GL11.GL_AMBIENT);
            error(GL11.GL_INVALID_ENUM);
            require(state.compatible() && queries == modeQueries, "Invalid material call changed tracked mode");
            GL11.glPushAttrib(GL11.GL_LIGHTING_BIT);
            GL11.glColorMaterial(GL11.GL_FRONT, GL11.GL_DIFFUSE);
            require(!state.compatible(), "Temporary material mode admitted");
            GL11.glPopAttrib();
            require(state.compatible(), "Material mode attribute restoration missed");
            GL11.glColorMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_SPECULAR);
            GL11.glColor4f(1, 0, 0, 1);
            GL11.glColorMaterial(GL11.GL_FRONT_AND_BACK, GL11.GL_AMBIENT_AND_DIFFUSE);
            require(!state.compatible(), "Color-tracked specular change missed");
            GL11.glMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, new float[]{0, 0, 0, 1});
            require(state.compatible(), "Specular recovery after mode switch missed");
            System.out.println("PASS 200 fog material transitions without readback; invalid calls, attributes and specular remain safe");
            int lightingQueries = queries;
            for (int update = 0; update < 200; update++) {
                GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_POSITION, new float[]{0, 1, 0, update % 2});
                GL11.glLightf(GL11.GL_LIGHT0, GL11.GL_LINEAR_ATTENUATION, 0.15F);
                require(state.compatible(), "Updated light rejected");
            }
            require(queries == lightingQueries, "Light updates triggered compatibility readback");
            GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_POSITION, new float[]{0, 1, 0, 0});
            System.out.println("PASS 200 light updates without compatibility state readback");
            GL11.glEnable(GL11.GL_LIGHT0);
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            require(state.compatible() && state.lightMask() == 1 && state.normalMode() == 1, "Lighting flag tracking");
            GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_POSITION, new float[]{0, 1, 0, 1});
            require(state.compatible(), "Positional light rejected");
            GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_POSITION, new float[]{0, 1, 0, 0});
            GL11.glLightModeli(GL11.GL_LIGHT_MODEL_TWO_SIDE, 1);
            require(!state.compatible(), "Two-sided lighting missed");
            GL11.glLightModeli(GL11.GL_LIGHT_MODEL_TWO_SIDE, 0);
            GL11.glMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, new float[]{1, 0, 0, 1});
            require(!state.compatible(), "Specular missed");
            GL11.glMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, new float[]{0, 0, 0, 1});
            require(state.compatible(), "Lighting restore missed");
            error(GL11.GL_NO_ERROR);
            GL11.glBegin(GL11.GL_POINTS);
            require(!state.compatible(), "Batch allowed inside begin/end");
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, new float[]{1, 0, 0, 1});
            GL11.glEnd();
            error(GL11.GL_INVALID_OPERATION);
            require(!state.compatible() && state.lightingEnabled(), "Legal material or illegal enable inside begin/end mishandled");
            GL11.glMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, new float[]{0, 0, 0, 1});
            require(state.compatible(), "Material recovery");
            GL11.glEnable(GL11.GL_LIGHTING);
            GL11.glSelectBuffer(org.lwjgl.BufferUtils.createIntBuffer(64));
            GL11.glRenderMode(GL11.GL_SELECT);
            require(!state.compatible(), "Selection mode missed");
            GL11.glRenderMode(GL11.GL_RENDER);
            require(state.compatible(), "Render mode recovery");
            boolean threw = false;
            try {
                GL11.glMaterialfv(GL11.GL_FRONT, GL11.GL_SPECULAR, new float[0]);
            } catch (IllegalArgumentException exception) {
                threw = true;
            }
            require(threw && state.compatible(), "Java binding exception recovery");
            GL11.glEnable(-1);
            error(GL11.GL_INVALID_ENUM);
            GL13.glActiveTexture(-1);
            require(state.compatible(), "Invalid active texture corrupted state");
            error(GL11.GL_INVALID_ENUM);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            int list = GL11.glGenLists(1);
            GL11.glNewList(list, GL11.GL_COMPILE);
            GL11.glEnable(GL11.GL_CLIP_PLANE0);
            require(!state.compatible(), "Batch allowed during display list");
            GL11.glEndList();
            require(state.compatible(), "Compile-only list changed cache");
            error(GL11.GL_NO_ERROR);
            GL11.glCallList(list);
            require(!state.compatible(), "Display list state change missed");
            GL11.glDisable(GL11.GL_CLIP_PLANE0);
            require(state.compatible(), "List recovery");
            error(GL11.GL_NO_ERROR);
            GL11.glDeleteLists(list, 1);
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT);
            GL11.glEnable(GL11.GL_CLIP_PLANE0);
            require(!state.compatible(), "Pushed state missed");
            GL11.glPopAttrib();
            require(state.compatible(), "PopAttrib restore missed");
            error(GL11.GL_NO_ERROR);
            GL11.glPopAttrib();
            require(state.compatible(), "Stack underflow corrupted tracking");
            error(GL11.GL_STACK_UNDERFLOW);
            int depth = GL11.glGetInteger(GL11.GL_MAX_ATTRIB_STACK_DEPTH);
            for (int i = 0; i < depth; i++) GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
            require(!state.compatible(), "Full attrib stack allowed");
            GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
            error(GL11.GL_STACK_OVERFLOW);
            for (int i = 0; i < depth; i++) GL11.glPopAttrib();
            require(state.compatible(), "Stack overflow recovery");
            for (int index = 4; index <= 6; index++) GL20C.glVertexAttrib4f(index, index, 2, 3, 4);
            GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
            for (int index = 4; index <= 6; index++) GL20C.glVertexAttrib4f(index, 9, 9, 9, 9);
            GL11.glPopAttrib();
            float[] attribute = new float[4];
            for (int index = 4; index <= 6; index++) {
                GL20C.glGetVertexAttribfv(index, GL20C.GL_CURRENT_VERTEX_ATTRIB, attribute);
                require(attribute[0] == index && attribute[1] == 2 && attribute[2] == 3 && attribute[3] == 4, "Generic attribute restore");
            }
            int vao = GL30C.glGenVertexArrays(), buffer = GL15C.glGenBuffers();
            GL30C.glBindVertexArray(vao);
            GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, buffer);
            GL15C.glBufferData(GL31C.GL_UNIFORM_BUFFER, 16384, GL15C.GL_STATIC_DRAW);
            GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, buffer, 256, 512);
            BatchGlState.Bindings previous = state.bindings();
            require(previous.vao == vao && previous.uniformBuffer == buffer && previous.slotBuffer == buffer
                    && previous.slotStart == 256 && previous.slotSize == 512, "Binding snapshot");
            GL30C.glBindVertexArray(0);
            GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER, 0, 0);
            GL30C.glBindVertexArray(previous.vao);
            GL30C.glBindBufferRange(GL31C.GL_UNIFORM_BUFFER, 0, previous.slotBuffer, previous.slotStart, previous.slotSize);
            GL15C.glBindBuffer(GL31C.GL_UNIFORM_BUFFER, previous.uniformBuffer);
            state.bindingsRestored();
            before = queries;
            require(state.bindings().vao == vao && state.compatible(), "Binding restoration");
            require(queries == before, "Restored bindings queried again");
            GL15C.glDeleteBuffers(buffer);
            GL30C.glDeleteVertexArrays(vao);
            require(state.bindings().vao == 0 && state.bindings().uniformBuffer == 0 && state.bindings().slotBuffer == 0, "Deletion invalidation");
            mixedBuffers(state);
            vaoRoundTrips(state);
            poseUploads(state);
            int mixed = mixedLists(state);
            GLFW.glfwMakeContextCurrent(second);
            GL.createCapabilities();
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
            BatchGlState other = BatchGlState.current();
            require(other != state && other.compatible() && !other.lightingEnabled(), "Context isolation");
            GL11.glNewList(mixed, GL11.GL_COMPILE);
            GL11.glEnable(GL11.GL_CLIP_PLANE0);
            GL11.glEndList();
            GL11.glFinish();
            GLFW.glfwMakeContextCurrent(first);
            GL.setCapabilities(caps);
            require(BatchGlState.current() == state && state.compatible() && state.lightingEnabled(), "Context restoration");
            before = queries;
            GL11.glCallList(mixed);
            require(!state.compatible() && queries > before, "Shared context replacement retained stale list certification");
            GL11.glDisable(GL11.GL_CLIP_PLANE0);
            require(state.compatible(), "Shared context replacement recovery");
            GL11.glDeleteLists(mixed, 4);
            GL11.glDeleteLists(earlyList, 1);
            error(GL11.GL_NO_ERROR);
            System.out.println("PASS compatibility invalidation, errors, display lists, attributes, bindings and contexts");
        } finally {
            GLFW.glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            GLFW.glfwDestroyWindow(second);
            GLFW.glfwDestroyWindow(first);
            GLFW.glfwTerminate();
        }
    }
}
