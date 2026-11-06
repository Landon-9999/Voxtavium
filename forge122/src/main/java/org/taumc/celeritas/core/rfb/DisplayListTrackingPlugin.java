// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.core.rfb;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtnewhorizons.retrofuturabootstrap.Main;
import com.gtnewhorizons.retrofuturabootstrap.api.ClassNodeHandle;
import com.gtnewhorizons.retrofuturabootstrap.api.ExtensibleClassLoader;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbClassTransformer;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbPlugin;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.taumc.celeritas.impl.config.ConfigPaths;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.Manifest;

public final class DisplayListTrackingPlugin implements RfbPlugin, RfbClassTransformer {
    private static final String CAPS = "org/lwjgl/opengl/GLCapabilities";
    private static final String GL = "org/lwjgl/opengl/GL";
    private static final String GL11 = "org/lwjgl/opengl/GL11";
    private static final String KNOWN = "celeritas$listStateKnown";
    private static final String COMPILING = "celeritas$listCompiling";

    @Override
    public RfbClassTransformer[] makeEarlyTransformers() {
        return enabled() ? new RfbClassTransformer[]{this, new BatchStateTrackingTransformer()} : new RfbClassTransformer[0];
    }

    private static boolean enabled() {
        if (Main.initialGameDir == null) return false;
        try {
            Path path = ConfigPaths.resolve(Main.initialGameDir.toPath().resolve("config"),
                    ConfigPaths.OPTIONS_FILE);
            if (!Files.exists(path)) return true;
            try (Reader reader = Files.newBufferedReader(path)) {
                JsonObject root = new JsonParser().parse(reader).getAsJsonObject();
                JsonObject advanced = root.getAsJsonObject("advanced");
                if (advanced == null) return true;
                String key = "use_srp_display_list_tracking";
                return !advanced.has(key) || advanced.get(key).getAsBoolean();
            }
        } catch (IOException | RuntimeException exception) {
            return false;
        }
    }

    @Override
    public String id() {
        return "display-list-state";
    }

    @Override
    public boolean shouldTransformClass(ExtensibleClassLoader loader, Context context, Manifest manifest,
                                        String name, ClassNodeHandle handle) {
        return handle.isPresent() && (name.equals("org.lwjgl.opengl.GL11")
                || name.equals("org.lwjgl.opengl.GLCapabilities"));
    }

    @Override
    public void transformClass(ExtensibleClassLoader loader, Context context, Manifest manifest,
                               String name, ClassNodeHandle handle) {
        transform(handle.getNode());
        handle.computeFrames();
    }

    public static void transform(ClassNode node) {
        if (node.name.equals(CAPS)) {
            if (node.fields.stream().anyMatch(field -> field.name.equals(KNOWN))) return;
            node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, KNOWN, "Z", null, null));
            node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, COMPILING, "Z", null, null));
        } else if (node.name.equals(GL11)) {
            MethodNode begin = findNative(node, "glNewList", "(II)V");
            MethodNode end = findNative(node, "glEndList", "()V");
            if (begin == null || end == null) return;
            wrap(begin, true);
            wrap(end, false);
            node.methods.add(query());
        }
    }

    private static MethodNode findNative(ClassNode node, String name, String descriptor) {
        return node.methods.stream().filter(method -> method.name.equals(name)
                && method.desc.equals(descriptor) && (method.access & Opcodes.ACC_NATIVE) != 0)
                .findFirst().orElse(null);
    }

    private static void wrap(MethodNode method, boolean begin) {
        method.access &= ~Opcodes.ACC_NATIVE;
        int local = begin ? 2 : 0;
        InsnList code = method.instructions;
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, GL, "getCapabilities", "()L" + CAPS + ";", false));
        code.add(new VarInsnNode(Opcodes.ASTORE, local));
        invalidate(code, local);
        LabelNode start = new LabelNode();
        LabelNode finish = new LabelNode();
        LabelNode failure = new LabelNode();
        code.add(start);
        if (begin) {
            code.add(new VarInsnNode(Opcodes.ILOAD, 0));
            code.add(new VarInsnNode(Opcodes.ILOAD, 1));
        }
        code.add(new VarInsnNode(Opcodes.ALOAD, local));
        code.add(new FieldInsnNode(Opcodes.GETFIELD, CAPS, method.name, "J"));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "org/lwjgl/system/Checks", "check", "(J)J", false));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "org/lwjgl/system/JNI", "callV",
                begin ? "(IIJ)V" : "(J)V", false));
        code.add(finish);
        invalidate(code, local);
        code.add(new InsnNode(Opcodes.RETURN));
        code.add(failure);
        invalidate(code, local);
        code.add(new InsnNode(Opcodes.ATHROW));
        method.tryCatchBlocks.add(new TryCatchBlockNode(start, finish, failure, null));
        method.maxLocals = local + 1;
    }

    private static void invalidate(InsnList code, int local) {
        code.add(new VarInsnNode(Opcodes.ALOAD, local));
        code.add(new InsnNode(Opcodes.ICONST_0));
        code.add(new FieldInsnNode(Opcodes.PUTFIELD, CAPS, KNOWN, "Z"));
    }

    private static MethodNode query() {
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                "celeritas$isCompilingDisplayList", "()Z", null, null);
        InsnList code = method.instructions;
        LabelNode cached = new LabelNode();
        LabelNode notCompiling = new LabelNode();
        LabelNode store = new LabelNode();
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, GL, "getCapabilities", "()L" + CAPS + ";", false));
        code.add(new VarInsnNode(Opcodes.ASTORE, 0));
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new FieldInsnNode(Opcodes.GETFIELD, CAPS, KNOWN, "Z"));
        code.add(new JumpInsnNode(Opcodes.IFNE, cached));
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new IntInsnNode(Opcodes.SIPUSH, 0x0B33));
        code.add(new MethodInsnNode(Opcodes.INVOKESTATIC, GL11, "glGetInteger", "(I)I", false));
        code.add(new JumpInsnNode(Opcodes.IFEQ, notCompiling));
        code.add(new InsnNode(Opcodes.ICONST_1));
        code.add(new JumpInsnNode(Opcodes.GOTO, store));
        code.add(notCompiling);
        code.add(new InsnNode(Opcodes.ICONST_0));
        code.add(store);
        code.add(new FieldInsnNode(Opcodes.PUTFIELD, CAPS, COMPILING, "Z"));
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new InsnNode(Opcodes.ICONST_1));
        code.add(new FieldInsnNode(Opcodes.PUTFIELD, CAPS, KNOWN, "Z"));
        code.add(cached);
        code.add(new VarInsnNode(Opcodes.ALOAD, 0));
        code.add(new FieldInsnNode(Opcodes.GETFIELD, CAPS, COMPILING, "Z"));
        code.add(new InsnNode(Opcodes.IRETURN));
        return method;
    }
}
