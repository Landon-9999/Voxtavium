// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.pipeline.foss_transform.ShaderTransformer;
import org.taumc.glsl.ShaderParser;
import org.taumc.glsl.Transformer;
import org.taumc.glsl.grammar.GLSLParser;
import org.taumc.glsl.shadowed.org.antlr.v4.runtime.tree.ParseTree;

public final class LegacyEntityIdShaderPatcher {
    private LegacyEntityIdShaderPatcher() {
    }

    public static String patch(String source) {
        if (source == null || (!source.contains("entityId") && !source.contains("blockEntityId"))) {
            return source;
        }
        var parsed = ShaderParser.parseShader(source);
        var transformer = new Transformer(parsed.full());
        boolean changed = false;
        for (String name : new String[]{"entityId", "blockEntityId"}) {
            if (!transformer.hasVariable(name) && references(parsed.full(), name)) {
                transformer.injectVariable("uniform int " + name + ";");
                changed = true;
            }
        }
        if (!changed) {
            return source;
        }
        String header = ShaderTransformer.getFormattedShader(parsed.pre(), "").trim();
        String[] output = new String[1];
        transformer.mutateTree(tree -> output[0] = ShaderTransformer.getFormattedShader(tree, header));
        return output[0];
    }

    private static boolean references(ParseTree tree, String name) {
        if (tree instanceof GLSLParser.Primary_expressionContext expression && expression.getText().equals(name)) {
            return true;
        }
        for (int i = 0; i < tree.getChildCount(); i++) {
            if (references(tree.getChild(i), name)) {
                return true;
            }
        }
        return false;
    }
}
