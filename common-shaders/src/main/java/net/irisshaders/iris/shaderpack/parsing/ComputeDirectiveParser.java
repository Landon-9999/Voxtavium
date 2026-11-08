package net.irisshaders.iris.shaderpack.parsing;

import kroppeb.stareval.exception.ParseException;
import kroppeb.stareval.expression.Expression;
import kroppeb.stareval.function.FunctionContext;
import kroppeb.stareval.function.FunctionReturn;
import kroppeb.stareval.function.Type;
import kroppeb.stareval.parser.Parser;
import kroppeb.stareval.resolver.ExpressionResolver;
import net.irisshaders.iris.parsing.IrisFunctions;
import net.irisshaders.iris.parsing.IrisOptions;
import net.irisshaders.iris.shaderpack.programs.ComputeSource;
import org.joml.Vector2f;
import org.joml.Vector3i;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public class ComputeDirectiveParser {
	public static void setComputeWorkGroups(ComputeSource source, ConstDirectiveParser.ConstDirective directive) {
		if (!directive.getValue().startsWith("ivec3")) {
			IRIS_LOGGER.error("Failed to process " + directive + ": value was not a valid ivec3 constructor");
		}

		String ivec3Args = directive.getValue().substring("ivec3".length()).trim();

		if (!ivec3Args.startsWith("(") || !ivec3Args.endsWith(")")) {
			IRIS_LOGGER.error("Failed to process " + directive + ": value was not a valid ivec3 constructor");
		}

		ivec3Args = ivec3Args.substring(1, ivec3Args.length() - 1);

		String[] parts = ivec3Args.split(",");

		for (int i = 0; i < parts.length; i++) {
			parts[i] = parts[i].trim();
		}

		if (parts.length != 3) {
			IRIS_LOGGER.error("Failed to process " + directive +
				": expected 3 arguments to a ivec3 constructor, got " + parts.length);
		}

		try {
			source.setWorkGroups(new Vector3i(
				Integer.parseInt(parts[0]),
				Integer.parseInt(parts[1]),
				Integer.parseInt(parts[2])));
		} catch (NumberFormatException e) {
			IRIS_LOGGER.error("Failed to process " + directive, e);
		}
	}

	public static void setComputeWorkGroupsRelative(ComputeSource source, ConstDirectiveParser.ConstDirective directive,
												  List<ConstDirectiveParser.ConstDirective> constDirectives) {
		if (!directive.getValue().startsWith("vec2")) {
			IRIS_LOGGER.error("Failed to process " + directive + ": value was not a valid vec2 constructor");
		}

		String vec2Args = directive.getValue().substring("vec2".length()).trim();

		if (!vec2Args.startsWith("(") || !vec2Args.endsWith(")")) {
			IRIS_LOGGER.error("Failed to process " + directive + ": value was not a valid vec2 constructor");
		}

		vec2Args = vec2Args.substring(1, vec2Args.length() - 1);

		String[] parts = vec2Args.split(",");

		for (int i = 0; i < parts.length; i++) {
			parts[i] = parts[i].trim();
		}

		if (parts.length != 2) {
			IRIS_LOGGER.error("Failed to process " + directive +
				": expected 2 arguments to a vec2 constructor, got " + parts.length);
		}

		try {
			float x;
			float y;
			try {
				x = Float.parseFloat(parts[0]);
				y = Float.parseFloat(parts[1]);
			} catch (NumberFormatException e) {
				ConstantContext constants = new ConstantContext(constDirectives);
				x = constants.evaluate(Type.Float, parts[0]).floatReturn;
				y = constants.evaluate(Type.Float, parts[1]).floatReturn;
			}
			source.setWorkGroupRelative(new Vector2f(x, y));
		} catch (ParseException | RuntimeException e) {
			IRIS_LOGGER.error("Failed to process " + directive, e);
		}
	}

	private static final class ConstantContext implements FunctionContext {
		private final Map<String, ConstDirectiveParser.ConstDirective> declarations = new HashMap<>();
		private final Map<String, Expression> values = new HashMap<>();
		private final Set<String> evaluating = new HashSet<>();
		private final ExpressionResolver resolver;

		private ConstantContext(List<ConstDirectiveParser.ConstDirective> directives) {
			for (ConstDirectiveParser.ConstDirective directive : directives) {
				if (directive.getType() == ConstDirectiveParser.Type.INT
						|| directive.getType() == ConstDirectiveParser.Type.FLOAT) {
					declarations.put(directive.getKey(), directive);
				}
			}
			resolver = new ExpressionResolver(IrisFunctions.functions, name -> {
				ConstDirectiveParser.ConstDirective declaration = declarations.get(name);
				return declaration == null ? null : typeOf(declaration);
			});
		}

		private static Type typeOf(ConstDirectiveParser.ConstDirective directive) {
			return directive.getType() == ConstDirectiveParser.Type.INT ? Type.Int : Type.Float;
		}

		private FunctionReturn evaluate(Type type, String expression) throws ParseException {
			FunctionReturn result = new FunctionReturn();
			try {
				if (type == Type.Int) {
					result.intReturn = Integer.parseInt(expression);
				} else {
					result.floatReturn = Float.parseFloat(expression);
				}
				return result;
			} catch (NumberFormatException e) {
				resolver.resolveExpression(type, Parser.parse(expression, IrisOptions.options))
						.evaluateTo(this, result);
				return result;
			}
		}

		@Override
		public Expression getVariable(String name) {
			Expression value = values.get(name);
			if (value != null) {
				return value;
			}
			ConstDirectiveParser.ConstDirective declaration = declarations.get(name);
			if (declaration == null) {
				throw new IllegalArgumentException("Unknown compute constant: " + name);
			}
			if (!evaluating.add(name)) {
				throw new IllegalArgumentException("Cyclic compute constant: " + name);
			}
			try {
				Type type = typeOf(declaration);
				value = type.createConstant(evaluate(type, declaration.getValue()));
				values.put(name, value);
				return value;
			} catch (ParseException e) {
				throw new IllegalArgumentException("Invalid compute constant: " + name, e);
			} finally {
				evaluating.remove(name);
			}
		}

		@Override
		public boolean hasVariable(String name) {
			return declarations.containsKey(name);
		}
	}
}
