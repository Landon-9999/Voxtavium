// SPDX-License-Identifier: LGPL-3.0-only
import com.gtnewhorizons.retrofuturabootstrap.api.ClassNodeHandle;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLCapabilities;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.taumc.celeritas.core.rfb.DisplayListTrackingPlugin;
import org.taumc.celeritas.impl.render.model.DisplayListState;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.security.ProtectionDomain;

public final class DisplayListStateCheck {
    private static int queries;
    private static boolean countQueries = true;

    public static void premain(String arguments, Instrumentation instrumentation) {
        instrumentation.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(ClassLoader loader, String name, Class<?> type,
                                    ProtectionDomain domain, byte[] bytes) {
                if ("batch".equals(arguments)) {
                    if (!name.equals("org/taumc/celeritas/core/rfb/state/BatchGlState")) return null;
                    ClassNodeHandle handle = new ClassNodeHandle(bytes);
                    for (MethodNode method : handle.getNode().methods) {
                        for (AbstractInsnNode instruction : method.instructions.toArray()) {
                            if (!(instruction instanceof MethodInsnNode call) || !call.owner.startsWith("org/lwjgl/opengl/")
                                    || !(call.name.startsWith("glGet") || call.name.equals("glIsEnabled") || call.name.equals("glIsList"))) continue;
                            AbstractInsnNode previous = call.getPrevious();
                            while (previous != null && previous.getOpcode() < 0) previous = previous.getPrevious();
                            if (method.name.equals("compatible") && call.name.equals("glGetInteger") && (previous instanceof LdcInsnNode constant
                                    && Integer.valueOf(0x8B8D).equals(constant.cst)
                                    || previous instanceof IntInsnNode integer && integer.operand == GL11.GL_MATRIX_MODE)) continue;
                            InsnList counter = new InsnList();
                            counter.add(new LdcInsnNode(method.name + ":" + call.name + ":" + (previous instanceof LdcInsnNode constant ? constant.cst : previous instanceof IntInsnNode integer ? integer.operand : previous.getOpcode())));
                            counter.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "BatchStateCheck", "countQuery", "(Ljava/lang/String;)V", false));
                            method.instructions.insertBefore(call, counter);
                        }
                    }
                    handle.computeMaxs();
                    return handle.computeBytes();
                }
                if (!name.equals("org/lwjgl/opengl/GL11") && !name.equals("org/lwjgl/opengl/GLCapabilities")) return null;
                ClassNodeHandle handle = new ClassNodeHandle(bytes);
                ClassNode node = handle.getNode();
                if (!"fallback".equals(arguments)) DisplayListTrackingPlugin.transform(node);
                for (MethodNode method : node.methods) {
                    if (method.name.equals("glGetInteger") && method.desc.equals("(I)I")) {
                        InsnList code = new InsnList();
                        code.add(new VarInsnNode(Opcodes.ILOAD, 0));
                        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "DisplayListStateCheck", "countQuery", "(I)V", false));
                        method.instructions.insert(code);
                    }
                }
                handle.computeFrames();
                return handle.computeBytes();
            }
        });
    }

    public static void countQuery(int parameter) {
        if (parameter == GL11.GL_LIST_INDEX) queries++;
    }

    private static void state(boolean expected, int expectedQueries) {
        int before = queries;
        if (DisplayListState.isCompiling() != expected) throw new AssertionError("Incorrect compilation state");
        if (countQueries && queries - before != expectedQueries) throw new AssertionError("Expected " + expectedQueries + " queries, got " + (queries - before));
    }

    private static void error(int expected) {
        int actual = GL11.glGetError();
        if (actual != expected) throw new AssertionError("Expected GL error " + expected + ", got " + actual);
    }

    public static void main(String[] arguments) throws Exception {
        boolean fallback = arguments.length > 0 && arguments[0].endsWith("fallback");
        if (arguments.length > 0 && arguments[0].startsWith("rfb")) {
            countQueries = false;
            if (!fallback) GL11.class.getMethod("celeritas$isCompilingDisplayList");
        }
        boolean headless = Boolean.getBoolean("celeritas.test.headless");
        GLFW.glfwInitHint(GLFW.GLFW_PLATFORM, headless ? GLFW.GLFW_PLATFORM_NULL : GLFW.GLFW_PLATFORM_X11);
        if (!GLFW.glfwInit()) throw new AssertionError("GLFW initialization failed");
        if (headless) GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_CREATION_API, GLFW.GLFW_EGL_CONTEXT_API);
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        long first = GLFW.glfwCreateWindow(32, 32, "display-list-state-check", 0, 0);
        long second = GLFW.glfwCreateWindow(32, 32, "display-list-state-check", 0, 0);
        if (first == 0 || second == 0) throw new AssertionError("Context creation failed");
        try {
            GLFW.glfwMakeContextCurrent(first);
            GLCapabilities firstCaps = GL.createCapabilities();
            state(false, 1);
            for (int i = 0; i < 10000; i++) state(false, fallback ? 1 : 0);
            int list = GL11.glGenLists(1);
            GL11.glNewList(list, GL11.GL_COMPILE);
            state(true, 1);
            state(true, fallback ? 1 : 0);
            GL11.glColor4f(0.25F, 0.5F, 0.75F, 1);
            GL11.glNewList(list + 1, GL11.GL_COMPILE);
            state(true, 1);
            error(GL11.GL_INVALID_OPERATION);
            GLFW.glfwMakeContextCurrent(second);
            GL.createCapabilities();
            state(false, 1);
            GLFW.glfwMakeContextCurrent(first);
            GL.setCapabilities(firstCaps);
            state(true, fallback ? 1 : 0);
            GL11.glEndList();
            state(false, 1);
            error(GL11.GL_NO_ERROR);
            GL11.glCallList(list);
            float[] color = new float[4];
            GL11.glGetFloatv(GL11.GL_CURRENT_COLOR, color);
            if (color[0] != 0.25F || color[1] != 0.5F || color[2] != 0.75F) throw new AssertionError("Display list did not execute");
            GL11.glEndList();
            state(false, 1);
            error(GL11.GL_INVALID_OPERATION);
            GL11.glNewList(0, GL11.GL_COMPILE);
            state(false, 1);
            error(GL11.GL_INVALID_VALUE);
            GL11.glNewList(list, -1);
            state(false, 1);
            error(GL11.GL_INVALID_ENUM);
            GL11.glNewList(list, GL11.GL_COMPILE_AND_EXECUTE);
            state(true, 1);
            GL11.glColor4f(1, 0, 0, 1);
            GL11.glEndList();
            state(false, 1);
            GL11.glGetFloatv(GL11.GL_CURRENT_COLOR, color);
            if (color[0] != 1 || color[1] != 0 || color[2] != 0) throw new AssertionError("Compile-and-execute changed");
            error(GL11.GL_NO_ERROR);
            GL11.class.getMethod("glNewList", int.class, int.class).invoke(null, list, GL11.GL_COMPILE);
            state(true, 1);
            GL11.class.getMethod("glEndList").invoke(null);
            state(false, 1);
            GL11.glDeleteLists(list, 1);
            System.out.println("PASS " + (fallback ? "fallback" : "tracked") + ": repeated reads, compilation, errors, contexts, reflection"
                    + (countQueries ? "; GL_LIST_INDEX queries=" + queries : ""));
        } finally {
            GLFW.glfwMakeContextCurrent(0);
            GL.setCapabilities(null);
            GLFW.glfwDestroyWindow(second);
            GLFW.glfwDestroyWindow(first);
            GLFW.glfwTerminate();
        }
    }
}
