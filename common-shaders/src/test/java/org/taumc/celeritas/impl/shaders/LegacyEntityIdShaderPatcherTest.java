// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LegacyEntityIdShaderPatcherTest {
    @Test
    void suppliesReferencedUndeclaredIds() {
        String source = "#version 130\nvoid main(){gl_Position=vec4(float(entityId + blockEntityId));}";
        String patched = LegacyEntityIdShaderPatcher.patch(source);
        String compact = patched.replaceAll("\\s+", "");
        assertTrue(compact.contains("uniformintentityId;"), patched);
        assertTrue(compact.contains("uniformintblockEntityId;"), patched);
        assertTrue(compact.indexOf("uniformintentityId;") < compact.indexOf("voidmain"));
        assertEquals(patched, LegacyEntityIdShaderPatcher.patch(patched));
    }

    @Test
    void preservesPackDeclarationsAndUnrelatedNames() {
        for (String source : new String[]{
                "#version 130\nuniform int entityId;void main(){gl_Position=vec4(float(entityId));}",
                "#version 130\nuniform int other, entityId;void main(){gl_Position=vec4(float(entityId));}",
                "#version 130\nvoid main(){int entityId=3;gl_Position=vec4(float(entityId));}",
                "#version 130\n// entityId\n/* blockEntityId */void main(){gl_Position=gl_Vertex;}",
                "#version 130\nuniform int entityIdOther;void main(){gl_Position=vec4(float(entityIdOther));}",
                "#version 130\nstruct Data {int entityId;};uniform Data data;void main(){gl_Position=vec4(float(data.entityId));}"}) {
            assertEquals(source, LegacyEntityIdShaderPatcher.patch(source));
        }
        assertNull(LegacyEntityIdShaderPatcher.patch(null));
    }

    @Test
    void fastBlockIdsStillUsePerVertexTransport() {
        String patched = LegacyEntityIdShaderPatcher.patch(
                "#version 130\nvoid main(){gl_Position=vec4(float(entityId + blockEntityId));}");
        patched = FastBlockEntityShaderPatcher.patch(patched, FastBlockEntityShaderPatcher.Stage.VERTEX, false);
        String compact = patched.replaceAll("\\s+", "");
        assertTrue(compact.contains("uniformintentityId;"), patched);
        assertFalse(compact.contains("uniformintblockEntityId;"), patched);
        assertTrue(patched.contains("celeritas_vertexBlockEntityId"), patched);
    }

    @Test
    void missingIdFailsBeforePatchAndCompilesAfterForEachRoute(@TempDir Path directory) throws Exception {
        try {
            assumeTrue(new ProcessBuilder("glslangValidator", "--version").start().waitFor() == 0);
        } catch (IOException unavailable) {
            assumeTrue(false, "glslangValidator is not installed");
        }
        String source = "#version 130\nout float mat;void main(){mat=0.9;if(entityId==1803)mat=0.8;gl_Position=gl_Vertex;}";
        Path vertex = directory.resolve("block.vert");
        Files.writeString(vertex, source);
        Process original = new ProcessBuilder("glslangValidator", vertex.toString()).redirectErrorStream(true).start();
        String errors = new String(original.getInputStream().readAllBytes());
        assertNotEquals(0, original.waitFor());
        assertTrue(errors.contains("entityId"), errors);
        for (String route : new String[]{"block", "fast_block", "fbp_placement"}) {
            String patched = LegacyEntityIdShaderPatcher.patch(source);
            if (route.equals("fast_block")) {
                patched = FastBlockEntityShaderPatcher.patch(patched, FastBlockEntityShaderPatcher.Stage.VERTEX, false);
            }
            Files.writeString(vertex, patched);
            Process validator = new ProcessBuilder("glslangValidator", vertex.toString()).redirectErrorStream(true).start();
            String output = new String(validator.getInputStream().readAllBytes());
            assertEquals(0, validator.waitFor(), route + ": " + output);
        }
    }
}
