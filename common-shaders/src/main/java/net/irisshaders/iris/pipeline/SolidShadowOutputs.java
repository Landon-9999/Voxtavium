package net.irisshaders.iris.pipeline;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL43C;
import org.taumc.glsl.ShaderParser;
import org.taumc.glsl.grammar.GLSLParser;

final class SolidShadowOutputs {
    private static final int[] OUTPUT_PROPERTIES = {GL43C.GL_LOCATION, GL43C.GL_ARRAY_SIZE};

    static int activeMask(int program, String fragment, int limit) {
        var caps = GL.getCapabilities();
        if (!caps.OpenGL43 && !caps.GL_ARB_program_interface_query) {
            return namedOutputMask(program, fragment, limit);
        }
        int count = GL43C.glGetProgramInterfacei(program, GL43C.GL_PROGRAM_OUTPUT, GL43C.GL_ACTIVE_RESOURCES);
        int mask = 0;
        int[] values = new int[2];
        for (int i = 0; i < count; i++) {
            GL43C.glGetProgramResourceiv(program, GL43C.GL_PROGRAM_OUTPUT, i, OUTPUT_PROPERTIES, null, values);
            if (values[0] < 0) continue;
            for (int location = values[0]; location < limit && location < values[0] + values[1]; location++) {
                mask |= 1 << location;
            }
        }
        return mask;
    }

    static int namedOutputMask(int program, String fragment, int limit) {
        int mask = 0;
        for (var external : ShaderParser.parseShader(fragment).full().external_declaration()) {
            var declaration = external.declaration();
            var list = declaration == null ? null : declaration.init_declarator_list();
            if (list == null) continue;
            var first = list.single_declaration();
            var type = first.fully_specified_type();
            var qualifiers = type.type_qualifier();
            if (qualifiers == null || qualifiers.single_type_qualifier().stream().noneMatch(
                    q -> q.storage_qualifier() != null && q.storage_qualifier().OUT() != null)) continue;
            boolean arrayType = type.type_specifier().array_specifier() != null;
            mask |= locations(program, first.typeless_declaration(), arrayType, limit);
            for (var variable : list.typeless_declaration()) {
                mask |= locations(program, variable, arrayType, limit);
            }
        }
        return mask;
    }

    private static int locations(int program, GLSLParser.Typeless_declarationContext variable, boolean arrayType, int limit) {
        String name = variable.IDENTIFIER().getText();
        if (!arrayType && variable.array_specifier() == null) {
            int location = GL30C.glGetFragDataLocation(program, name);
            return location >= 0 && location < limit ? 1 << location : 0;
        }
        int mask = 0;
        for (int i = 0; i < limit; i++) {
            int location = GL30C.glGetFragDataLocation(program, name + '[' + i + ']');
            if (location >= 0 && location < limit) mask |= 1 << location;
        }
        return mask;
    }

    static int[] drawBuffers(int mask, int[] requested, int limit) {
        if (requested != null) {
            for (int target : requested) {
                if (target >= limit) {
                    requested = null;
                    limit = 2;
                    break;
                }
            }
        }
        int count = requested == null ? limit : requested.length;
        mask &= (1 << count) - 1;
        if (requested != null) {
            for (int i = 0; i < count; i++) {
                if (requested[i] < 0) mask &= ~(1 << i);
            }
        }
        int[] buffers = new int[Integer.SIZE - Integer.numberOfLeadingZeros(mask)];
        for (int i = 0; i < buffers.length; i++) {
            buffers[i] = (mask & (1 << i)) == 0 ? -1 : requested == null ? i : requested[i];
        }
        return buffers;
    }
}
