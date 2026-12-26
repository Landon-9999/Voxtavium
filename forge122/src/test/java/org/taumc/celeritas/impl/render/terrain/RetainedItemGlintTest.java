package org.taumc.celeritas.impl.render.terrain;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryUtil;
import org.taumc.celeritas.core.rfb.state.BatchGlState;

import java.nio.ByteBuffer;
import java.util.Arrays;

public final class RetainedItemGlintTest {
    private static final int SIZE = 32;

    public static void main(String[] args) throws Exception {
        GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_PLATFORM_NULL);
        check(GLFW.glfwInit(), "GLFW initialization");
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_EGL_CONTEXT_API);
        long window = GLFW.glfwCreateWindow(SIZE, SIZE, "glint fixture", 0, 0);
        check(window != 0, "EGL context");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        try {
            run(true);
            run(false);
        } finally {
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static void run(boolean defaultArray) throws Exception {
        int framebuffer = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, framebuffer);
        int output = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, output);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, SIZE, SIZE, 0,
                GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, output, 0);
        check(GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE, "framebuffer");
        int texture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, 2, 2, 0, GL11.GL_RGBA,
                GL11.GL_UNSIGNED_BYTE, new int[]{0xff1030ff, 0xff80ff20, 0xffff2040, 0xffb09070});
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glViewport(0, 0, SIZE, SIZE);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glLoadIdentity();
        GL11.glOrtho(-1, 1, -1, 1, -2, 2);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        int[] vertices = vertices();
        int oldArray = defaultArray ? 0 : GL30.glGenVertexArrays();
        int oldBuffer = GL15.glGenBuffers();
        GL30.glBindVertexArray(oldArray);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
        GL13.glClientActiveTexture(GL13.GL_TEXTURE1);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        RetainedItemGlint mesh = new RetainedItemGlint(vertices);
        state(oldArray, oldBuffer);
        int vao = handle(mesh, "vertexArray"), vbo = handle(mesh, "vertexBuffer");
        check(GL30.glIsVertexArray(vao) && GL15.glIsBuffer(vbo), "allocated geometry");
        retainedState(vao, vbo);
        checkOverlayBindings(mesh, oldArray, oldBuffer);
        float[] first = null;
        boolean animated = false;
        for (int scenario = 0; scenario < 24; scenario++) {
            setup(scenario);
            float[] expected = render(() -> clientDraw(vertices));
            state(oldArray, oldBuffer);
            setup(scenario);
            float[] actual = render(mesh::draw);
            state(oldArray, oldBuffer);
            retainedState(vao, vbo);
            check(Arrays.stream(toDouble(actual)).anyMatch(value -> value > 0.01), "visible output");
            for (int pixel = 0; pixel < actual.length; pixel++) {
                check(Math.abs(expected[pixel] - actual[pixel]) < 0.00001f, "pixel parity at " + scenario + ":" + pixel);
            }
            if (first == null) first = actual;
            else animated |= !Arrays.equals(first, actual);
        }
        check(animated, "transforms and fog change output");
        for (int draw = 0; draw < 1000; draw++) {
            setup(draw % 24);
            mesh.draw();
        }
        check(vao == handle(mesh, "vertexArray") && vbo == handle(mesh, "vertexBuffer"), "geometry retained");
        state(oldArray, oldBuffer);
        check(RetainedItemGlint.canDraw(), "fixed-function admission");
        int program = program();
        GL20.glUseProgram(program);
        check(!RetainedItemGlint.canDraw(), "custom shader fallback");
        GL20.glUseProgram(0);
        GL20.glDeleteProgram(program);
        checkFullClientStack(mesh, oldArray, oldBuffer);
        checkTintRuns(oldArray, oldBuffer);
        mesh.delete();
        mesh.delete();
        check(!GL30.glIsVertexArray(vao) && !GL15.glIsBuffer(vbo), "geometry released");
        checkBindingTracking();
        check(GL11.glGetError() == GL11.GL_NO_ERROR, "OpenGL errors");
        System.out.println("PASS: caller VAO " + (defaultArray ? "zero" : "nonzero")
                + ", 24 glint and 3 tinted pixel comparisons, 1000 retained draws, 16 tracked-binding cases, retained arrays, full client stack, shader fallback and deletion");
    }

    private static void checkTintRuns(int vao, int vbo) throws Exception {
        var runs = new RetainedItemGlint.TintRuns();
        check(!runs.append(0, vertices()), "varying tinted vertex colors require the CPU path");
        int[][] quads = {vertices(), vertices(), vertices(), vertices(), vertices(), vertices()};
        int[] base = {0x7080a0d0, 0x7080a0d0, 0, 0x9080a0d0, 0x50ffffff, 0x4080a0d0};
        int[] vertices = new int[quads.length * 28];
        for (int i = 0; i < quads.length; i++) {
            for (int v = 0; v < 4; v++) {
                int offset = v * 7 + 3;
                quads[i][offset] = i == 2 ? quads[i][offset] & 0x60ffffff : base[i];
            }
            System.arraycopy(quads[i], 0, vertices, i * 28, 28);
        }

        setup(0);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_LIGHT0);
        GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        RetainedItemGlint mesh = new RetainedItemGlint(vertices);
        try {
            int[] indices = {0, 0, -1, 1, 1, 0};
            float[] last = null;
            for (int pass = 0; pass < 3; pass++) {
                if (pass == 2) indices[5] = 1;
                int[] palette = {pass == 0 ? 0x0030c090 : 0x80f06010, 0x105070f0};
                int[] expectedVertices = vertices.clone();
                runs.size = 0;
                for (int i = 0; i < indices.length; i++) {
                    check(runs.append(indices[i], quads[i]), "eligible tint run");
                    if (indices[i] == -1) continue;
                    check(runs.indices[runs.size - 1] == indices[i] && runs.baseColors[runs.size - 1] == base[i],
                            "item color lookup and baked RGBA for each run");
                    int tint = palette[indices[i]];
                    int color = (base[i] & 0xff000000)
                            | ((base[i] & 255) * (tint >>> 16 & 255) / 255)
                            | ((base[i] >>> 8 & 255) * (tint >>> 8 & 255) / 255 << 8)
                            | ((base[i] >>> 16 & 255) * (tint & 255) / 255 << 16);
                    for (int v = 0; v < 4; v++) expectedVertices[i * 28 + v * 7 + 3] = color;
                    runs.colors[runs.size - 1] = color;
                }
                check(runs.size == 5, "only adjacent identical tint and base colors coalesce");
                float[] expected = render(() -> clientDraw(expectedVertices));
                float[] current = {0.125f, 0.5f, 0.25f, 0.75f};
                GL11.glColor4fv(current);
                float[] actual = render(() -> mesh.draw(runs));
                float[] restored = new float[4];
                GL11.glGetFloatv(GL11.GL_CURRENT_COLOR, restored);
                check(Arrays.equals(current, restored), "caller color restored");
                state(vao, vbo);
                retainedState(handle(mesh, "vertexArray"), handle(mesh, "vertexBuffer"));
                check(!Arrays.equals(actual, last), "changed item color or index changes the rendered pixels");
                last = actual;
                for (int pixel = 0; pixel < actual.length; pixel++) {
                    check(Math.abs(expected[pixel] - actual[pixel]) < 0.00001f, "tinted pixel parity at " + pass + ":" + pixel);
                }
            }
            check(Arrays.equals(render(() -> clientDraw(vertices)), render(mesh::draw)), "plain draw still uses baked colors");
            runs.size = 0;
            for (int i = 0; i < runs.indices.length; i++) check(runs.append(i, quads[0]), "bounded tint run");
            check(!runs.append(0, quads[0]), "fragmented tints require the CPU path");
        } finally {
            GL11.glDisable(GL11.GL_COLOR_MATERIAL);
            GL11.glDisable(GL11.GL_LIGHT0);
            GL11.glDisable(GL11.GL_LIGHTING);
            mesh.delete();
        }
    }

    private static void checkFullClientStack(RetainedItemGlint mesh, int vao, int vbo) {
        int depth = GL11.glGetInteger(GL11.GL_CLIENT_ATTRIB_STACK_DEPTH);
        int maximum = GL11.glGetInteger(GL11.GL_MAX_CLIENT_ATTRIB_STACK_DEPTH);
        try {
            for (int index = depth; index < maximum; index++) GL11.glPushClientAttrib(0);
            mesh.draw();
            check(GL11.glGetInteger(GL11.GL_CLIENT_ATTRIB_STACK_DEPTH) == maximum, "caller client stack untouched");
            check(GL11.glGetError() == GL11.GL_NO_ERROR, "no client stack overflow");
            state(vao, vbo);
        } finally {
            while (GL11.glGetInteger(GL11.GL_CLIENT_ATTRIB_STACK_DEPTH) > depth) GL11.glPopClientAttrib();
        }
    }

    private static void retainedState(int vao, int vbo) {
        int previousArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousTexture = GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE);
        GL30.glBindVertexArray(vao);
        GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
        try {
            for (int binding : new int[]{GL15.GL_VERTEX_ARRAY_BUFFER_BINDING,
                    GL15.GL_COLOR_ARRAY_BUFFER_BINDING, GL15.GL_TEXTURE_COORD_ARRAY_BUFFER_BINDING,
                    GL15.GL_NORMAL_ARRAY_BUFFER_BINDING}) {
                check(GL11.glGetInteger(binding) == vbo, "retained array still references its VBO");
            }
            for (int array : new int[]{GL11.GL_VERTEX_ARRAY, GL11.GL_COLOR_ARRAY,
                    GL11.GL_TEXTURE_COORD_ARRAY, GL11.GL_NORMAL_ARRAY}) {
                check(GL11.glIsEnabled(array), "retained array enabled");
            }
            check(GL11.glGetPointer(GL11.GL_VERTEX_ARRAY_POINTER) == 0, "retained vertex offset");
            check(GL11.glGetPointer(GL11.GL_COLOR_ARRAY_POINTER) == 12, "retained color offset");
            check(GL11.glGetPointer(GL11.GL_TEXTURE_COORD_ARRAY_POINTER) == 16, "retained texture offset");
            check(GL11.glGetPointer(GL11.GL_NORMAL_ARRAY_POINTER) == 24, "retained normal offset");
            GL13.glClientActiveTexture(GL13.GL_TEXTURE1);
            check(!GL11.glIsEnabled(GL11.GL_TEXTURE_COORD_ARRAY), "caller texture array isolated");
        } finally {
            GL30.glBindVertexArray(previousArray);
            GL13.glClientActiveTexture(previousTexture);
        }
    }

    private static void checkOverlayBindings(RetainedItemGlint mesh, int vao, int vbo) throws Exception {
        BatchGlState tracker = new BatchGlState();
        var dirty = BatchGlState.class.getDeclaredField("vaoDirty");
        dirty.setAccessible(true);
        check(tracker.vertexArrayBinding() == vao, "initial caller VAO");
        int list = GL11.glGenLists(1);
        int other = GL30.glGenVertexArrays();
        try {
            GL11.glNewList(list, GL11.GL_COMPILE);
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glEndList();
            observe(tracker, BatchGlState.END_LIST, 0);
            for (int pass = 0; pass < 3; pass++) {
                GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
                observe(tracker, BatchGlState.PUSH_ATTRIB, GL11.GL_CURRENT_BIT);
                GL11.glCallList(list);
                observe(tracker, BatchGlState.CALL_LIST, list);
                GL11.glPopAttrib();
                observe(tracker, BatchGlState.POP_ATTRIB, 0);
                check(!dirty.getBoolean(tracker), "overlay must not force a VAO query");
                check(tracker.vertexArrayBinding() == vao, "overlay kept caller VAO");
                mesh.draw();
                state(vao, vbo);
            }
            GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
            GL30.glBindVertexArray(other);
            observe(tracker, BatchGlState.VAO, other);
            check(tracker.vertexArrayBinding() == other, "explicit VAO switch");
            GL11.glPopClientAttrib();
            observe(tracker, BatchGlState.BINDINGS, 0);
            check(tracker.vertexArrayBinding() == vao, "client stack restored caller VAO");
            GL30.glBindVertexArray(other);
            observe(tracker, BatchGlState.VAO, other);
            check(tracker.vertexArrayBinding() == other, "VAO before deletion");
            GL30.glDeleteVertexArrays(other);
            other = 0;
            observe(tracker, BatchGlState.DELETE_VAOS, 0);
            check(tracker.vertexArrayBinding() == 0, "deleting bound VAO restores zero");
        } finally {
            GL30.glBindVertexArray(vao);
            if (other != 0) GL30.glDeleteVertexArrays(other);
            GL11.glDeleteLists(list, 1);
        }
    }

    private static void observe(BatchGlState tracker, int operation, int first) {
        tracker.before(operation);
        tracker.after(operation, first, 0, true);
    }

    private static void checkBindingTracking() throws Exception {
        var vao = BatchGlState.class.getDeclaredField("vaoBinding");
        vao.setAccessible(true);
        var dirty = new java.lang.reflect.Field[3];
        String[] names = {"vaoDirty", "uniformBufferDirty", "slotDirty"};
        for (int index = 0; index < names.length; index++) {
            dirty[index] = BatchGlState.class.getDeclaredField(names[index]);
            dirty[index].setAccessible(true);
        }
        for (int binding : new int[]{0, 73}) {
            for (int mask = 0; mask < 8; mask++) {
                BatchGlState state = new BatchGlState();
                vao.setInt(state, binding);
                for (int index = 0; index < 3; index++) dirty[index].setBoolean(state, (mask & (1 << index)) != 0);
                long saved = state.saveClientArrayBindings();
                state.before(BatchGlState.VAO);
                state.after(BatchGlState.VAO, 42, 0, true);
                state.before(BatchGlState.BINDINGS);
                state.after(BatchGlState.BINDINGS, 0, 0, true);
                for (var field : dirty) check(field.getBoolean(state), "pop invalidates tracked bindings");
                state.restoreClientArrayBindings(saved);
                check(vao.getInt(state) == binding, "tracked VAO restored");
                for (int index = 0; index < 3; index++) {
                    check(dirty[index].getBoolean(state) == ((mask & (1 << index)) != 0), "binding knowledge preserved");
                }
            }
        }
    }

    private static void setup(int scenario) {
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        GL11.glRotatef(scenario * 7, 0, 0, 1);
        GL11.glScalef(0.65f + (scenario % 3) * 0.1f, 0.9f, 1);
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        GL11.glLoadIdentity();
        GL11.glTranslatef(scenario * 0.07f, scenario * -0.03f, 0);
        GL11.glRotatef(scenario % 2 == 0 ? -50 : 10, 0, 0, 1);
        GL11.glScalef(8, 8, 8);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_COLOR, GL11.GL_ONE);
        if (scenario % 4 == 0) GL11.glDisable(GL11.GL_FOG);
        else {
            GL11.glEnable(GL11.GL_FOG);
            GL11.glFogi(GL11.GL_FOG_MODE, new int[]{0, GL11.GL_LINEAR, GL11.GL_EXP, GL11.GL_EXP2}[scenario % 4]);
            GL11.glFogf(GL11.GL_FOG_START, 0);
            GL11.glFogf(GL11.GL_FOG_END, 1);
            GL11.glFogf(GL11.GL_FOG_DENSITY, 0.8f);
        }
    }

    private static int[] vertices() {
        int[] data = new int[28];
        float[][] positions = {{-0.8f, -0.8f}, {0.8f, -0.8f}, {0.8f, 0.8f}, {-0.8f, 0.8f}};
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 7;
            data[offset] = Float.floatToRawIntBits(positions[vertex][0]);
            data[offset + 1] = Float.floatToRawIntBits(positions[vertex][1]);
            data[offset + 2] = Float.floatToRawIntBits(-0.5f);
            data[offset + 3] = 0xff802040 + vertex * 0x00081010;
            data[offset + 4] = Float.floatToRawIntBits(vertex == 1 || vertex == 2 ? 1 : 0);
            data[offset + 5] = Float.floatToRawIntBits(vertex >= 2 ? 1 : 0);
            data[offset + 6] = 0x007f0000;
        }
        return data;
    }

    private static void clientDraw(int[] vertices) {
        int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int vbo = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int client = GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE);
        ByteBuffer data = MemoryUtil.memAlloc(vertices.length * 4);
        data.asIntBuffer().put(vertices);
        try {
            GL30.glBindVertexArray(0);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, 28, data);
            GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, 28, data.position(12));
            GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 28, data.position(16));
            GL11.glNormalPointer(GL11.GL_BYTE, 28, data.position(24));
            for (int array : new int[]{GL11.GL_VERTEX_ARRAY, GL11.GL_COLOR_ARRAY, GL11.GL_TEXTURE_COORD_ARRAY, GL11.GL_NORMAL_ARRAY}) {
                GL11.glEnableClientState(array);
            }
            GL11.glDrawArrays(GL11.GL_QUADS, 0, vertices.length / 7);
        } finally {
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            GL13.glClientActiveTexture(client);
            MemoryUtil.memFree(data);
        }
    }

    private static float[] render(Runnable draw) {
        GL11.glClearColor(0, 0, 0, 0);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        draw.run();
        float[] pixels = new float[SIZE * SIZE * 4];
        GL11.glReadPixels(0, 0, SIZE, SIZE, GL11.GL_RGBA, GL11.GL_FLOAT, pixels);
        return pixels;
    }

    private static void state(int vao, int vbo) {
        check(GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING) == vao, "restored VAO");
        check(GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING) == vbo, "restored VBO");
        check(GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE) == GL13.GL_TEXTURE1, "restored client texture");
        check(GL11.glIsEnabled(GL11.GL_TEXTURE_COORD_ARRAY), "restored texture array");
    }

    private static int handle(RetainedItemGlint mesh, String name) throws Exception {
        var field = RetainedItemGlint.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(mesh);
    }

    private static int program() {
        int program = GL20.glCreateProgram();
        for (int type : new int[]{GL20.GL_VERTEX_SHADER, GL20.GL_FRAGMENT_SHADER}) {
            int shader = GL20.glCreateShader(type);
            GL20.glShaderSource(shader, type == GL20.GL_VERTEX_SHADER
                    ? "#version 120\nvoid main(){gl_Position=gl_Vertex;}"
                    : "#version 120\nvoid main(){gl_FragColor=vec4(1);}");
            GL20.glCompileShader(shader);
            check(GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) != 0, "shader compile");
            GL20.glAttachShader(program, shader);
            GL20.glDeleteShader(shader);
        }
        GL20.glLinkProgram(program);
        check(GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != 0, "program link");
        return program;
    }

    private static double[] toDouble(float[] values) {
        double[] result = new double[values.length];
        for (int i = 0; i < values.length; i++) result[i] = values[i];
        return result;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
