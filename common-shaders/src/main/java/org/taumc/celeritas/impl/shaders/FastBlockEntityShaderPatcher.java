// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.pipeline.foss_transform.ShaderTransformer;
import org.taumc.glsl.ShaderParser;
import org.taumc.glsl.Transformer;

public final class FastBlockEntityShaderPatcher {
    public enum Stage { VERTEX, GEOMETRY, FRAGMENT }

    private FastBlockEntityShaderPatcher() {
    }

    public static String patch(String source, Stage stage, boolean geometry) {
        if (source == null) {
            return null;
        }
        var parsed = ShaderParser.parseShader(source);
        var transformer = new Transformer(parsed.full());
        if (transformer.hasVariable("blockEntityId")) {
            transformer.removeVariable("blockEntityId");
        }
        String vertexId = "celeritas_vertexBlockEntityId";
        String geometryId = "celeritas_geometryBlockEntityId";
        switch (stage) {
            case VERTEX -> {
                transformer.replaceExpression("blockEntityId", vertexId);
                transformer.injectVariable("in int celeritas_BlockEntityId;");
                transformer.injectVariable("flat out int " + vertexId + ";");
                transformer.prependMain(vertexId + " = celeritas_BlockEntityId;");
            }
            case GEOMETRY -> {
                transformer.replaceExpression("blockEntityId", vertexId + "[0]");
                transformer.injectVariable("flat in int " + vertexId + "[];");
                transformer.injectVariable("flat out int " + geometryId + ";");
                transformer.rename("EmitVertex", "celeritas_emitBlockEntityVertex");
                transformer.injectFunction("void celeritas_emitBlockEntityVertex() { "
                        + geometryId + " = " + vertexId + "[0]; EmitVertex(); }");
            }
            case FRAGMENT -> {
                String input = geometry ? geometryId : vertexId;
                transformer.replaceExpression("blockEntityId", input);
                transformer.injectVariable("flat in int " + input + ";");
            }
        }
        String header = ShaderTransformer.getFormattedShader(parsed.pre(), "").trim();
        String[] output = new String[1];
        transformer.mutateTree(tree -> output[0] = ShaderTransformer.getFormattedShader(tree, header));
        return output[0];
    }
}
