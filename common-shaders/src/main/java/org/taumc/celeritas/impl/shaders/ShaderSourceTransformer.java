// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaders;

import org.taumc.glsl.ShaderParser;
import org.taumc.glsl.ShaderPrinter;
import org.taumc.glsl.Transformer;
import org.taumc.glsl.grammar.GLSLParser;

public final class ShaderSourceTransformer extends Transformer {
    public ShaderSourceTransformer(GLSLParser.Translation_unitContext root) {
        super(prepareEmptyMain(root));
    }

    @Override
    public void makeOutDeclaration(GLSLParser.Single_declarationContext input, String name) {
        String type = ShaderPrinter.getFormattedShader(input.fully_specified_type());
        injectVariable(type.replaceFirst("\\bin\\b", "out") + " " + name + ";");
    }

    private static GLSLParser.Translation_unitContext prepareEmptyMain(GLSLParser.Translation_unitContext root) {
        for (var declaration : root.external_declaration()) {
            var function = declaration.function_definition();
            if (function == null || !"main".equals(function.function_prototype().IDENTIFIER().getText())) {
                continue;
            }
            var body = function.compound_statement_no_new_scope();
            if (body.statement_list() == null) {
                var statements = ShaderParser.parseSnippet(";", GLSLParser::statement_list);
                statements.parent = body;
                body.children.add(1, statements);
            }
        }
        return root;
    }
}
