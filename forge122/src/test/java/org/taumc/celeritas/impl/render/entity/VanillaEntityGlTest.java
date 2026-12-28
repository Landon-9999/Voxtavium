package org.taumc.celeritas.impl.render.entity;

import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class VanillaEntityGlTest {
    public static void main(String[] args) throws IOException {
        check(GLFW.glfwInit(), "GLFW initialization");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long window = GLFW.glfwCreateWindow(1, 1, "entity fixture", 0, 0);
        check(window != 0, "OpenGL context");
        GLFW.glfwMakeContextCurrent(window);
        GL.createCapabilities();
        try {
            portal();
            heldBlock();
            check(GL11.glGetError() == GL11.GL_NO_ERROR, "OpenGL errors");
        } finally {
            GLFW.glfwDestroyWindow(window);
            GLFW.glfwTerminate();
        }
    }

    private static void portal() throws IOException {
        int program = GL20.glCreateProgram();
        attach(program, GL20.GL_VERTEX_SHADER, "vsh");
        attach(program, GL20.GL_FRAGMENT_SHADER, "fsh");
        GL20.glLinkProgram(program);
        check(GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) != 0, GL20.glGetProgramInfoLog(program));
        GL20.glUseProgram(program);
        check(!VanillaEndPortalRenderer.render(null, 0, 0, 0, 0, 2), "reject caller program before initialization");
        check(GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == program, "preserve caller program");
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, GL30.glGenFramebuffers());
        attachment(GL30.GL_COLOR_ATTACHMENT0, GL30.GL_RGBA32F);
        attachment(GL30.GL_DEPTH_ATTACHMENT, GL14.GL_DEPTH_COMPONENT24);
        check(GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE, "framebuffer");
        GL11.glViewport(0, 0, 1, 1);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glClearColor(0, 0, 0.5f, 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_Layers"), 2);
        GL20.glUniform1i(GL20.glGetUniformLocation(program, "u_Stars"), 2);
        GL20.glUniform3fv(GL20.glGetUniformLocation(program, "u_Color[0]"), new float[]{1, 1, 1, 1, 1, 1});
        for (int unit : new int[]{GL13.GL_TEXTURE0, GL13.GL_TEXTURE2}) {
            GL13.glActiveTexture(unit);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, GL11.glGenTextures());
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        }
        int reference = GL20.glGetUniformLocation(program, "u_AlphaRef");
        GlStateManager.enableAlpha();
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
        pixel(reference, 0, 1, 0, 1, 0.5f, true);
        pixel(reference, 0.05f, 0.1f, 0, 0, 0.5f, false);
        pixel(reference, 0.5f, 0, 0.5f, 0, 0.25f, true);
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.75f);
        pixel(reference, 0.5f, 1, 0, 1, 0.5f, true);
        GlStateManager.disableAlpha();
        pixel(reference, 0.5f, 0.25f, 0.5f, 1, 0.25f, true);
        GL20.glUseProgram(0);
        GL20.glDeleteProgram(program);
    }

    private static void attach(int program, int type, String extension) throws IOException {
        int shader = GL20.glCreateShader(type);
        String path = "/assets/sodium/shaders/blocks/end_portal." + extension;
        try (var stream = VanillaEntityGlTest.class.getResourceAsStream(path)) {
            check(stream != null, path);
            GL20.glShaderSource(shader, new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
        GL20.glCompileShader(shader);
        check(GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) != 0, GL20.glGetShaderInfoLog(shader));
        GL20.glAttachShader(program, shader);
        GL20.glDeleteShader(shader);
    }

    private static void attachment(int slot, int format) {
        int buffer = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, buffer);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, format, 1, 1);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, slot, GL30.GL_RENDERBUFFER, buffer);
    }

    private static void pixel(int reference, float sky, float star, float red, float green, float blue, boolean depth) {
        GL13.glActiveTexture(GL13.GL_TEXTURE2);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, 1, 1, 0, GL11.GL_RGBA, GL11.GL_FLOAT,
                new float[]{0, 1, 0, star});
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, 1, 1, 0, GL11.GL_RGBA, GL11.GL_FLOAT,
                new float[]{1, 0, 0, sky});
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        boolean alpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT);
        VanillaEndPortalRenderer.setupBlend(reference);
        GL11.glRectf(-1, -1, 1, 1);
        GL11.glPopAttrib();
        check(GL11.glIsEnabled(GL11.GL_ALPHA_TEST) == alpha, "caller alpha test");
        float[] actual = new float[4];
        GL11.glReadPixels(0, 0, 1, 1, GL11.GL_RGBA, GL11.GL_FLOAT, actual);
        check(actual[0] == red && actual[1] == green && actual[2] == blue,
                "portal color for " + sky + ", " + star + ": " + Arrays.toString(actual));
        GL11.glReadPixels(0, 0, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, actual);
        check((actual[0] < 1) == depth, "portal depth for " + sky + ", " + star);
    }

    private static void heldBlock() {
        float[] ambient = {0.125f, 0.25f, 0.5f, 1};
        float[] first = {1, 0.25f, 0, 1};
        float[] second = {0, 0.75f, 1, 1};
        GL11.glLightModelfv(GL11.GL_LIGHT_MODEL_AMBIENT, ambient);
        GL11.glLightfv(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, first);
        GL11.glLightfv(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, second);
        var failure = new IllegalStateException();
        try {
            VanillaHeldBlockLighting.render(null, null, null, null, false, args -> {
                float[] black = {0, 0, 0, 1};
                lights(new float[]{1, 1, 1, 1}, black, black);
                GlStateManager.enableLighting();
                GlStateManager.enableColorMaterial();
                GlStateManager.shadeModel(GL11.GL_FLAT);
                VanillaHeldBlockLighting.render(null, null, null, null, false, nested -> null);
                throw failure;
            });
            throw new AssertionError("renderer failure lost");
        } catch (IllegalStateException e) {
            if (e != failure) throw e;
        }
        lights(ambient, first, second);
        GlStateManager.enableLighting();
        GlStateManager.enableColorMaterial();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        check(GL11.glIsEnabled(GL11.GL_LIGHTING), "cached lighting");
        check(GL11.glIsEnabled(GL11.GL_COLOR_MATERIAL), "cached color material");
        check(GL11.glGetInteger(GL11.GL_SHADE_MODEL) == GL11.GL_FLAT, "cached shade model");
        GlStateManager.disableLighting();
        GlStateManager.disableColorMaterial();
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
    }

    private static void lights(float[] ambient, float[] first, float[] second) {
        float[] actual = new float[4];
        GL11.glGetFloatv(GL11.GL_LIGHT_MODEL_AMBIENT, actual);
        check(Arrays.equals(ambient, actual), "ambient light");
        GL11.glGetLightfv(GL11.GL_LIGHT0, GL11.GL_DIFFUSE, actual);
        check(Arrays.equals(first, actual), "first diffuse light");
        GL11.glGetLightfv(GL11.GL_LIGHT1, GL11.GL_DIFFUSE, actual);
        check(Arrays.equals(second, actual), "second diffuse light");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
