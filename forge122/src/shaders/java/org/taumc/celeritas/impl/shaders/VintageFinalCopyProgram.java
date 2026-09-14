// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import com.google.common.collect.ImmutableSet;
import net.irisshaders.iris.gl.program.Program;
import net.irisshaders.iris.gl.program.ProgramBuilder;

import java.util.function.IntSupplier;

public final class VintageFinalCopyProgram {
    private static final String VERTEX = """
            #version 330 compatibility
            layout(location = 0) in vec3 position;
            layout(location = 1) in vec2 uv;
            out vec2 texcoord;
            void main() {
                gl_Position = vec4(position.xy * 2.0 - 1.0, 0.0, 1.0);
                texcoord = uv;
            }
            """;
    private static final String FRAGMENT = """
            #version 330 compatibility
            uniform sampler2D sourceColor;
            in vec2 texcoord;
            layout(location = 0) out vec4 color;
            void main() {
                color = textureLod(sourceColor, texcoord, 0.0);
            }
            """;

    private VintageFinalCopyProgram() {
    }

    public static Program create(IntSupplier sourceTexture) {
        ProgramBuilder builder = ProgramBuilder.begin("celeritas_final_copy", VERTEX, null, FRAGMENT, ImmutableSet.of());
        builder.addDynamicSampler(sourceTexture, "sourceColor");
        return builder.build();
    }
}
