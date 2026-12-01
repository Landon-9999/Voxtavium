import org.lwjgl.BufferUtils;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import org.taumc.celeritas.impl.shaders.FastEntityMaterialBatch;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

public final class FastEntityMaterialBatchCheck {
    public static void main(String[] args) {
        GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, GLFW.GLFW_PLATFORM_NULL);
        check(GLFW.glfwInit(), "GLFW initialization");
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_EGL_CONTEXT_API);
        long window = GLFW.glfwCreateWindow(16, 16, "FER shader batches", 0, 0);
        check(window != 0, "EGL context");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        try {
            int program = program();
            GL20.glUseProgram(program);
            GL11.glViewport(0, 0, 16, 16);
            GL11.glColor4f(1, 1, 1, 0.7f);
            GL13.glMultiTexCoord2f(GL13.GL_TEXTURE1, 0.8f, 0.9f);
            GL13.glMultiTexCoord4f(GL13.GL_TEXTURE0, 0.1f, 0.2f, 0.3f, 0.4f);
            GL11.glNormal3f(0.25f, 0.5f, 0.75f);
            GL13.glActiveTexture(GL13.GL_TEXTURE2);
            GL20.glVertexAttrib2f(12, 0.125f, 0.25f);
            GL20.glVertexAttrib4f(13, 0.5f, 0, 0, 1);
            int vbo = GL15.glGenBuffers();
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, 4096L, GL15.GL_STATIC_DRAW);
            GL20.glVertexAttribPointer(12, 2, GL11.GL_FLOAT, false, 16, 0L);
            GL20.glEnableVertexAttribArray(12);
            GL20.glVertexAttribPointer(13, 4, GL11.GL_BYTE, true, 16, 8L);
            GL20.glEnableVertexAttribArray(13);
            int vao = GL30.glGenVertexArrays();
            GL30.glBindVertexArray(vao);
            GL13.glClientActiveTexture(GL13.GL_TEXTURE1);
            GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            FastEntityMaterialBatch batch = new FastEntityMaterialBatch();
            for (int mask = 0; mask < 4; mask++) {
                for (int repeat = 0; repeat < 8; repeat++) {
                    batch.begin();
                    quad(batch, 127 << 16);
                    batch.draw(mask, false);
                    pixel((mask & 1) != 0 ? 102 : 32, (mask & 1) != 0 ? 153 : 64,
                            (mask & 2) != 0 ? 255 : 128, 143);
                    check(GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING) == vao, "VAO restored");
                    check(GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING) == vbo, "VBO restored");
                    check(GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE) == GL13.GL_TEXTURE1, "client texture restored");
                    check(GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE) == GL13.GL_TEXTURE2, "active texture restored");
                    currentValues();
                    check(GL11.glIsEnabled(GL11.GL_TEXTURE_COORD_ARRAY), "lightmap array restored");
                    GL30.glBindVertexArray(0);
                    check(GL20.glGetVertexAttribi(12, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED) == 1, "midpoint array restored");
                    check(GL20.glGetVertexAttribi(13, GL20.GL_VERTEX_ATTRIB_ARRAY_ENABLED) == 1, "tangent array restored");
                    check(GL20.glGetVertexAttribi(12, GL20.GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING) == vbo, "midpoint VBO restored");
                    GL30.glBindVertexArray(vao);
                    check(GL11.glGetError() == GL11.GL_NO_ERROR, "OpenGL errors");
                }
            }
            batch.begin();
            for (int i = 0; i < 2049; i++) quad(batch, 127 << 16);
            batch.draw(3, false);
            pixel(102, 153, 255, 143);
            batch.begin();
            quad(batch, 0);
            batch.draw(3, false);
            pixel(32, 64, 128, 0);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            batch.begin();
            batch.draw(3, false);
            pixel(0, 0, 0, 0);
            int clientDepth = GL11.glGetInteger(GL11.GL_CLIENT_ATTRIB_STACK_DEPTH);
            int clientMax = GL11.glGetInteger(GL11.GL_MAX_CLIENT_ATTRIB_STACK_DEPTH);
            int serverDepth = GL11.glGetInteger(GL11.GL_ATTRIB_STACK_DEPTH);
            int serverMax = GL11.glGetInteger(GL11.GL_MAX_ATTRIB_STACK_DEPTH);
            for (int i = clientDepth; i < clientMax; i++) GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
            for (int i = serverDepth; i < serverMax; i++) GL11.glPushAttrib(GL11.GL_CURRENT_BIT);
            batch.begin();
            quad(batch, 127 << 16);
            batch.draw(3, false);
            check(GL11.glGetError() == GL11.GL_NO_ERROR, "draw with full attribute stacks");
            check(GL11.glGetInteger(GL11.GL_CLIENT_ATTRIB_STACK_DEPTH) == clientMax, "caller client stack preserved");
            check(GL11.glGetInteger(GL11.GL_ATTRIB_STACK_DEPTH) == serverMax, "caller server stack preserved");
            pixel(102, 153, 255, 143);
            for (int i = clientDepth; i < clientMax; i++) GL11.glPopClientAttrib();
            for (int i = serverDepth; i < serverMax; i++) GL11.glPopAttrib();
            GL30.glBindVertexArray(0);
            batch.begin();
            quad(batch, 127 << 16);
            batch.draw(3, false);
            pixel(102, 153, 255, 143);
            check(GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING) == 0, "default VAO restored");
            check(GL20.glGetVertexAttribi(12, GL20.GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING) == vbo, "default VAO pointers preserved");
            batch.delete();
            batch.delete();
            batch.begin();
            quad(batch, 127 << 16);
            batch.draw(3, false);
            pixel(102, 153, 255, 143);
            batch.delete();
            GL20.glUseProgram(0);
            GL20.glDeleteProgram(program);
            GL30.glBindVertexArray(0);
            GL30.glDeleteVertexArrays(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL15.glDeleteBuffers(vbo);
            check(GL11.glGetError() == GL11.GL_NO_ERROR, "final OpenGL errors");
            System.out.println("PASS: 38 pixel checks; attribute masks, current values, buffer growth, invalid-normal fallback, empty batches, caller state, full attribute stacks, deletion and recreation");
        } finally {
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static void currentValues() {
        FloatBuffer values = BufferUtils.createFloatBuffer(4);
        GL11.glGetFloatv(GL11.GL_CURRENT_NORMAL, values);
        close(values, 0.25f, 0.5f, 0.75f);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glGetFloatv(GL11.GL_CURRENT_TEXTURE_COORDS, values);
        close(values, 0.1f, 0.2f, 0.3f, 0.4f);
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL20.glGetVertexAttribfv(12, GL20.GL_CURRENT_VERTEX_ATTRIB, values);
        close(values, 0.125f, 0.25f, 0, 1);
        GL20.glGetVertexAttribfv(13, GL20.GL_CURRENT_VERTEX_ATTRIB, values);
        close(values, 0.5f, 0, 0, 1);
    }

    private static void close(FloatBuffer actual, float... expected) {
        for (int i = 0; i < expected.length; i++) {
            check(Math.abs(actual.get(i) - expected[i]) < 0.00001f, "current value " + i);
        }
    }

    private static void quad(FastEntityMaterialBatch batch, int normal) {
        batch.vertex(-1, -1, 0, 0.2f, 0.4f, normal);
        batch.vertex(1, -1, 0, 0.6f, 0.4f, normal);
        batch.vertex(1, 1, 0, 0.6f, 0.8f, normal);
        batch.vertex(-1, 1, 0, 0.2f, 0.8f, normal);
    }

    private static void pixel(int r, int g, int b, int a) {
        ByteBuffer pixel = BufferUtils.createByteBuffer(4);
        GL11.glReadPixels(8, 8, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixel);
        int[] expected = {r, g, b, a};
        for (int i = 0; i < 4; i++) {
            check(Math.abs((pixel.get(i) & 255) - expected[i]) <= 1,
                    "pixel channel " + i + ": expected " + expected[i] + ", got " + (pixel.get(i) & 255));
        }
    }

    private static int program() {
        int vertex = shader(GL20.GL_VERTEX_SHADER, "#version 120\nattribute vec2 mc_midTexCoord; attribute vec4 at_tangent; varying vec4 value; void main() { gl_Position = gl_Vertex; value = vec4(mc_midTexCoord, at_tangent.x, gl_Color.a * gl_MultiTexCoord1.x * abs(gl_Normal.z)); }");
        int fragment = shader(GL20.GL_FRAGMENT_SHADER, "#version 120\nvarying vec4 value; void main() { gl_FragColor = value; }");
        int program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vertex);
        GL20.glAttachShader(program, fragment);
        GL20.glBindAttribLocation(program, 12, "mc_midTexCoord");
        GL20.glBindAttribLocation(program, 13, "at_tangent");
        GL20.glLinkProgram(program);
        check(GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_TRUE, GL20.glGetProgramInfoLog(program));
        GL20.glDetachShader(program, vertex);
        GL20.glDetachShader(program, fragment);
        GL20.glDeleteShader(vertex);
        GL20.glDeleteShader(fragment);
        return program;
    }

    private static int shader(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        check(GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_TRUE, GL20.glGetShaderInfoLog(shader));
        return shader;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
