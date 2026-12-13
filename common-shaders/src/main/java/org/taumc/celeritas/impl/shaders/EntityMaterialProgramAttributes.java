package org.taumc.celeritas.impl.shaders;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryStack;

import java.nio.IntBuffer;
import java.util.Map;
import java.util.WeakHashMap;

public final class EntityMaterialProgramAttributes {
    public static final int MID_UV = 1;
    public static final int TANGENT = 2;
    public static final int ALL = MID_UV | TANGENT;
    private static final ThreadLocal<Map<GLCapabilities, Int2IntOpenHashMap>> PROGRAMS =
            ThreadLocal.withInitial(WeakHashMap::new);

    private EntityMaterialProgramAttributes() {
    }

    public static void register(int program) {
        Int2IntOpenHashMap programs = PROGRAMS.get().computeIfAbsent(GL.getCapabilities(), ignored -> {
            Int2IntOpenHashMap result = new Int2IntOpenHashMap();
            result.defaultReturnValue(ALL);
            return result;
        });
        programs.remove(program);
        if (GL20C.glGetProgrami(program, GL20C.GL_LINK_STATUS) == GL11C.GL_TRUE) {
            programs.put(program, inspect(program));
        }
    }

    private static int inspect(int program) {
        int mask = 0;
        int count = GL20C.glGetProgrami(program, GL20C.GL_ACTIVE_ATTRIBUTES);
        int maxLength = GL20C.glGetProgrami(program, GL20C.GL_ACTIVE_ATTRIBUTE_MAX_LENGTH);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer size = stack.mallocInt(1);
            IntBuffer type = stack.mallocInt(1);
            for (int index = 0; index < count; index++) {
                String name = GL20C.glGetActiveAttrib(program, index, maxLength, size, type);
                int location = GL20C.glGetAttribLocation(program, name);
                if (location < 0) continue;
                if (type.get(0) != GL11C.GL_FLOAT && type.get(0) != GL20C.GL_FLOAT_VEC2
                        && type.get(0) != GL20C.GL_FLOAT_VEC3 && type.get(0) != GL20C.GL_FLOAT_VEC4) return ALL;
                if (location <= 12 && location + size.get(0) > 12) mask |= MID_UV;
                if (location <= 13 && location + size.get(0) > 13) mask |= TANGENT;
            }
        }
        return mask;
    }

    public static int current() {
        Int2IntOpenHashMap programs = PROGRAMS.get().get(GL.getCapabilities());
        if (programs == null) return ALL;
        return programs.get(GL11C.glGetInteger(GL20C.GL_CURRENT_PROGRAM));
    }

    public static int forProgram(int program) {
        Int2IntOpenHashMap programs = PROGRAMS.get().get(GL.getCapabilities());
        return programs == null ? ALL : programs.get(program);
    }

    public static void forget(int program) {
        Int2IntOpenHashMap programs = PROGRAMS.get().get(GL.getCapabilities());
        if (programs != null) programs.remove(program);
    }
}
