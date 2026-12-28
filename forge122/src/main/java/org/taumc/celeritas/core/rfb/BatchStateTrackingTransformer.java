// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.core.rfb;

import com.gtnewhorizons.retrofuturabootstrap.api.ClassNodeHandle;
import com.gtnewhorizons.retrofuturabootstrap.api.ExtensibleClassLoader;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbClassTransformer;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.jar.Manifest;

public final class BatchStateTrackingTransformer implements RfbClassTransformer {
    private static final String CAPS = "org/lwjgl/opengl/GLCapabilities";
    private static final String STATE = "org/taumc/celeritas/core/rfb/state/BatchGlState";
    private static final String FIELD = "celeritas$batchState";
    private static final String MARKER = "celeritas$batchStateTracked";

    @Override
    public String id() {
        return "batch-state";
    }

    @Override
    public String[] sortAfter() {
        return new String[]{"celeritas-display-list:display-list-state"};
    }

    @Override
    public void onRegistration(ExtensibleClassLoader loader) {
        if (loader instanceof net.minecraft.launchwrapper.LaunchClassLoader launch) {
            launch.addClassLoaderExclusion("org.taumc.celeritas.core.rfb.state.");
        }
    }

    @Override
    public boolean shouldTransformClass(ExtensibleClassLoader loader, Context context, Manifest manifest,
                                        String name, ClassNodeHandle handle) {
        return handle.isPresent() && name.startsWith("org.lwjgl.opengl.");
    }

    @Override
    public void transformClass(ExtensibleClassLoader loader, Context context, Manifest manifest,
                               String name, ClassNodeHandle handle) {
        if (transform(handle.getNode())) handle.computeFrames();
    }

    public static boolean transform(ClassNode node) {
        if (node.fields.stream().anyMatch(field -> field.name.equals(MARKER) || field.name.equals(FIELD))) return false;
        if (node.name.equals(CAPS)) {
            node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, FIELD, "Ljava/lang/Object;", null, null));
            return true;
        }
        boolean changed = false;
        for (MethodNode method : node.methods) {
            int operation = operation(method.name);
            if (operation == 0 || (method.access & Opcodes.ACC_STATIC) == 0) continue;
            boolean nativeMethod = (method.access & Opcodes.ACC_NATIVE) != 0;
            if (!nativeMethod && !callsJni(method)) continue;
            if (nativeMethod) makeJava(method);
            observe(method, operation);
            changed = true;
        }
        if (changed) node.fields.add(new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL
                | Opcodes.ACC_SYNTHETIC, MARKER, "Z", null, 1));
        return changed;
    }

    private static boolean callsJni(MethodNode method) {
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.equals("org/lwjgl/system/JNI")) return true;
        }
        return false;
    }

    private static int operation(String original) {
        String name = original.startsWith("ngl") ? original.substring(1) : original;
        for (String suffix : new String[]{"ARB", "EXT", "OES", "NV", "APPLE"}) {
            if (name.endsWith(suffix)) name = name.substring(0, name.length() - suffix.length());
        }
        return switch (name) {
            case "glEnable" -> 1;
            case "glDisable" -> 2;
            case "glActiveTexture" -> 3;
            case "glBindVertexArray" -> 4;
            case "glBindBuffer" -> 5;
            case "glPopClientAttrib" -> 6;
            case "glPushAttrib" -> 7;
            case "glPopAttrib" -> 8;
            case "glCallLists", "glEnablei", "glDisablei", "glEnableIndexed", "glDisableIndexed" -> 9;
            case "glBegin" -> 10;
            case "glEnd" -> 11;
            case "glNewList" -> 12;
            case "glRenderMode" -> 13;
            case "glFogf", "glFogi", "glFogfv", "glFogiv", "glFogx", "glFogxv" -> 14;
            case "glLightf", "glLighti", "glLightfv", "glLightiv", "glLightx", "glLightxv" -> 15;
            case "glMaterialf", "glMateriali", "glMaterialfv", "glMaterialiv", "glMaterialx", "glMaterialxv" -> 16;
            case "glLightModelf", "glLightModeli", "glLightModelfv", "glLightModeliv", "glLightModelx", "glLightModelxv" -> 17;
            case "glColorMaterial" -> 18;
            case "glEndList" -> 19;
            case "glCallList" -> 20;
            case "glDeleteLists" -> 21;
            case "glGenLists" -> 22;
            case "glBindBufferBase", "glBindBufferRange", "glBindBufferOffset" -> 23;
            case "glBindBuffersBase", "glBindBuffersRange" -> 24;
            case "glBufferData", "glBufferStorage" -> 25;
            case "glNamedBufferData", "glNamedBufferStorage" -> 26;
            case "glDeleteBuffers" -> 27;
            case "glDeleteVertexArrays" -> 28;
            case "glMatrixMode" -> 29;
            case "glBindSampler", "glBindSamplers" -> 30;
            case "glDeleteSamplers" -> 31;
            case "glShadeModel" -> 32;
            default -> 0;
        };
    }

    private static void makeJava(MethodNode method) {
        method.access &= ~Opcodes.ACC_NATIVE;
        Type[] arguments = Type.getArgumentTypes(method.desc);
        Type result = Type.getReturnType(method.desc);
        StringBuilder descriptor = new StringBuilder("(");
        int local = 0, pointers = 0;
        for (Type argument : arguments) {
            method.instructions.add(new VarInsnNode(argument.getOpcode(Opcodes.ILOAD), local));
            descriptor.append(argument.getDescriptor());
            if (argument.getSort() == Type.LONG) pointers++;
            local += argument.getSize();
        }
        String entry = method.name.startsWith("ngl") ? method.name.substring(1) : method.name;
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "org/lwjgl/opengl/GL", "getCapabilities", "()L" + CAPS + ";", false));
        method.instructions.add(new FieldInsnNode(Opcodes.GETFIELD, CAPS, entry, "J"));
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "org/lwjgl/system/Checks", "check", "(J)J", false));
        descriptor.append("J)").append(result.getDescriptor());
        String dispatch = "call" + "P".repeat(pointers) + result.getDescriptor();
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "org/lwjgl/system/JNI", dispatch, descriptor.toString(), false));
        method.instructions.add(new InsnNode(result.getOpcode(Opcodes.IRETURN)));
        method.maxLocals = local;
    }

    private static void observe(MethodNode method, int operation) {
        Type[] arguments = Type.getArgumentTypes(method.desc);
        int first = -1, second = -1, parameterEnd = 0;
        for (int i = 0; i < arguments.length; i++) {
            if (arguments[i].getSort() == Type.INT) {
                if (i == 0) first = parameterEnd;
                if (i == 1) second = parameterEnd;
            }
            parameterEnd += arguments[i].getSize();
        }
        int stateLocal = Math.max(parameterEnd, method.maxLocals);
        LabelNode start = new LabelNode(), end = new LabelNode(), failure = new LabelNode(), absent = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "org/lwjgl/opengl/GL", "getCapabilities", "()L" + CAPS + ";", false));
        prefix.add(new FieldInsnNode(Opcodes.GETFIELD, CAPS, FIELD, "Ljava/lang/Object;"));
        prefix.add(new TypeInsnNode(Opcodes.CHECKCAST, STATE));
        prefix.add(new VarInsnNode(Opcodes.ASTORE, stateLocal));
        if (operation == 12 || operation == 19 || operation == 21 || operation == 22) {
            LabelNode present = new LabelNode();
            prefix.add(new VarInsnNode(Opcodes.ALOAD, stateLocal));
            prefix.add(new JumpInsnNode(Opcodes.IFNONNULL, present));
            prefix.add(new MethodInsnNode(Opcodes.INVOKESTATIC, STATE, "current", "()L" + STATE + ";", false));
            prefix.add(new VarInsnNode(Opcodes.ASTORE, stateLocal));
            prefix.add(present);
        }
        prefix.add(new VarInsnNode(Opcodes.ALOAD, stateLocal));
        prefix.add(new JumpInsnNode(Opcodes.IFNULL, absent));
        prefix.add(new VarInsnNode(Opcodes.ALOAD, stateLocal));
        prefix.add(new IntInsnNode(Opcodes.BIPUSH, operation));
        prefix.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, STATE, "before", "(I)V", false));
        prefix.add(absent);
        prefix.add(start);
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (instruction.getOpcode() >= Opcodes.IRETURN && instruction.getOpcode() <= Opcodes.RETURN) {
                if (operation == 22) {
                    InsnList capture = new InsnList();
                    capture.add(new InsnNode(Opcodes.DUP));
                    capture.add(new VarInsnNode(Opcodes.ISTORE, stateLocal + 1));
                    capture.add(callback(stateLocal, operation, stateLocal + 1, first, true));
                    method.instructions.insertBefore(instruction, capture);
                } else {
                    method.instructions.insertBefore(instruction, callback(stateLocal, operation, first, second, true));
                }
            }
        }
        method.instructions.insert(prefix);
        method.instructions.add(end);
        method.instructions.add(failure);
        method.instructions.add(callback(stateLocal, operation, first, second, false));
        method.instructions.add(new InsnNode(Opcodes.ATHROW));
        method.tryCatchBlocks.add(new TryCatchBlockNode(start, end, failure, null));
        method.maxLocals = stateLocal + (operation == 22 ? 2 : 1);
    }

    private static InsnList callback(int local, int operation, int first, int second, boolean success) {
        InsnList code = new InsnList();
        LabelNode absent = new LabelNode();
        code.add(new VarInsnNode(Opcodes.ALOAD, local));
        code.add(new JumpInsnNode(Opcodes.IFNULL, absent));
        code.add(new VarInsnNode(Opcodes.ALOAD, local));
        code.add(new IntInsnNode(Opcodes.BIPUSH, operation));
        code.add(first < 0 ? new InsnNode(Opcodes.ICONST_0) : new VarInsnNode(Opcodes.ILOAD, first));
        code.add(second < 0 ? new InsnNode(Opcodes.ICONST_0) : new VarInsnNode(Opcodes.ILOAD, second));
        code.add(new InsnNode(success ? Opcodes.ICONST_1 : Opcodes.ICONST_0));
        code.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, STATE, "after", "(IIIZ)V", false));
        code.add(absent);
        return code;
    }
}
