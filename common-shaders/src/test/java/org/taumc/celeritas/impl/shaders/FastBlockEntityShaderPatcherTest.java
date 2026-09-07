// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.taumc.glsl.ShaderParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.junit.jupiter.api.Assertions.*;

class FastBlockEntityShaderPatcherTest {
    @Test
    void vertexAndFragmentUseFlatPerVertexIds() {
        String vertex = FastBlockEntityShaderPatcher.patch("#version 130\nuniform int blockEntityId;\nvoid main(){gl_Position=gl_Vertex+vec4(float(blockEntityId));}", FastBlockEntityShaderPatcher.Stage.VERTEX, false);
        String fragment = FastBlockEntityShaderPatcher.patch("#version 130\nuniform int blockEntityId;\nvoid main(){gl_FragData[0]=vec4(float(blockEntityId));}", FastBlockEntityShaderPatcher.Stage.FRAGMENT, false);
        assertTrue(vertex.contains("celeritas_BlockEntityId"));
        assertTrue(vertex.contains("flat out int celeritas_vertexBlockEntityId"));
        assertTrue(fragment.contains("flat in int celeritas_vertexBlockEntityId"));
        assertFalse(vertex.contains("uniform int blockEntityId"));
        assertFalse(fragment.contains("uniform int blockEntityId"));
        assertNotNull(ShaderParser.parseShader(vertex));
        assertNotNull(ShaderParser.parseShader(fragment));
    }

    @Test
    void geometryWritesIdBeforeEveryEmittedVertex() {
        String source = "#version 150 compatibility\nlayout(triangles) in;\nlayout(triangle_strip,max_vertices=3) out;\nuniform int blockEntityId;\nvoid main(){for(int i=0;i<3;i++){gl_Position=gl_in[i].gl_Position;EmitVertex();}EndPrimitive();}";
        String geometry = FastBlockEntityShaderPatcher.patch(source, FastBlockEntityShaderPatcher.Stage.GEOMETRY, true);
        String compact = geometry.replaceAll("\\s+", "");
        assertTrue(compact.contains("voidceleritas_emitBlockEntityVertex()"), geometry);
        assertTrue(compact.contains("celeritas_geometryBlockEntityId=celeritas_vertexBlockEntityId[0]"), geometry);
        assertNotNull(ShaderParser.parseShader(geometry));
        String fragment = FastBlockEntityShaderPatcher.patch("#version 150 compatibility\nuniform int blockEntityId;void main(){gl_FragColor=vec4(blockEntityId);}", FastBlockEntityShaderPatcher.Stage.FRAGMENT, true);
        assertTrue(fragment.contains("flat in int celeritas_geometryBlockEntityId"));
    }

    @Test
    void absentGeometryIsUnchanged() {
        assertNull(FastBlockEntityShaderPatcher.patch(null, FastBlockEntityShaderPatcher.Stage.GEOMETRY, true));
    }

    @Test
    void linkStagesWithValidatorWhenAvailable(@TempDir Path directory) throws Exception {
        try {
            assumeTrue(new ProcessBuilder("glslangValidator", "--version").start().waitFor() == 0);
        } catch (IOException unavailable) {
            assumeTrue(false, "glslangValidator is not installed");
        }
        Path vertex = directory.resolve("batch.vert");
        Path geometry = directory.resolve("batch.geom");
        Path fragment = directory.resolve("batch.frag");
        Files.writeString(vertex, FastBlockEntityShaderPatcher.patch("#version 150 compatibility\nuniform int blockEntityId;void main(){gl_Position=gl_Vertex;}", FastBlockEntityShaderPatcher.Stage.VERTEX, true));
        Files.writeString(geometry, FastBlockEntityShaderPatcher.patch("#version 150 compatibility\nlayout(triangles) in;layout(triangle_strip,max_vertices=3) out;void main(){for(int i=0;i<3;i++){gl_Position=gl_in[i].gl_Position;EmitVertex();}EndPrimitive();}", FastBlockEntityShaderPatcher.Stage.GEOMETRY, true));
        Files.writeString(fragment, FastBlockEntityShaderPatcher.patch("#version 150 compatibility\nuniform int blockEntityId;void main(){gl_FragColor=vec4(float(blockEntityId));}", FastBlockEntityShaderPatcher.Stage.FRAGMENT, true));
        Process validator = new ProcessBuilder("glslangValidator", "-l", vertex.toString(), geometry.toString(), fragment.toString())
                .redirectErrorStream(true).start();
        String output = new String(validator.getInputStream().readAllBytes());
        assertEquals(0, validator.waitFor(), output);
    }
}
