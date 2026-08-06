package net.irisshaders.iris.shaderpack.parsing;

import net.irisshaders.iris.shaderpack.option.values.OptionValues;

import java.util.EmptyStackException;
import java.util.Stack;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class BooleanParser {
    private BooleanParser() {
    }

    public static boolean parse(String expression, OptionValues values) {
        try {
            StringBuilder option = new StringBuilder();
            Stack<Operation> operations = new Stack<>();
            Stack<Boolean> operands = new Stack<>();

            for (int i = 0; i < expression.length(); i++) {
                char character = expression.charAt(i);
                switch (character) {
                    case '!':
                        operations.push(Operation.NOT);
                        break;
                    case '&':
                        pushOption(option, values, operations, operands);
                        if (operations.isEmpty() || operations.peek() != Operation.AND) {
                            operations.push(Operation.OPEN);
                        }
                        i++;
                        operations.push(Operation.AND);
                        break;
                    case '|':
                        pushOption(option, values, operations, operands);
                        if (!operations.isEmpty() && operations.peek() == Operation.AND) {
                            evaluate(operations, operands, true);
                        }
                        i++;
                        operations.push(Operation.OR);
                        break;
                    case '(':
                        operations.push(Operation.OPEN);
                        break;
                    case ')':
                        pushOption(option, values, operations, operands);
                        if (!operations.isEmpty() && operations.peek() == Operation.AND) {
                            evaluate(operations, operands, true);
                        }
                        evaluate(operations, operands, true);
                        break;
                    case ' ':
                    case '\t':
                        break;
                    default:
                        option.append(character);
                        break;
                }
            }

            pushOption(option, values, operations, operands);
            evaluate(operations, operands, false);
            boolean result = operands.pop();
            if (!operands.isEmpty() || !operations.isEmpty()) {
                IRIS_LOGGER.warn("Failed to parse program condition '{}', defaulting to enabled", expression);
                return true;
            }
            return result;
        } catch (EmptyStackException exception) {
            IRIS_LOGGER.warn("Failed to parse program condition '{}', defaulting to enabled", expression);
            return true;
        }
    }

    private static void pushOption(StringBuilder option, OptionValues values, Stack<Operation> operations,
            Stack<Boolean> operands) {
        if (option.length() == 0) {
            return;
        }
        operands.push(processValue(option.toString(), values, operations));
        option.setLength(0);
    }

    private static boolean processValue(String value, OptionValues values, Stack<Operation> operations) {
        boolean result;
        if ("true".equals(value) || "1".equals(value)) {
            result = true;
        } else if ("false".equals(value) || "0".equals(value)) {
            result = false;
        } else {
            result = values != null && values.getBooleanValueOrDefault(value);
        }

        if (!operations.isEmpty() && operations.peek() == Operation.NOT) {
            operations.pop();
            return !result;
        }
        return result;
    }

    private static void evaluate(Stack<Operation> operations, Stack<Boolean> operands, boolean currentBracket) {
        boolean value = operands.pop();
        while (!operations.isEmpty() && (!currentBracket || operations.peek() != Operation.OPEN)) {
            value = operations.pop().compute(value, operands);
        }
        if (!operations.isEmpty() && operations.peek() == Operation.OPEN) {
            operations.pop();
            if (!operations.isEmpty() && operations.peek() == Operation.NOT) {
                value = operations.pop().compute(value, operands);
            }
        }
        operands.push(value);
    }

    private enum Operation {
        AND {
            @Override
            boolean compute(boolean value, Stack<Boolean> operands) {
                return operands.pop() && value;
            }
        },
        OR {
            @Override
            boolean compute(boolean value, Stack<Boolean> operands) {
                return operands.pop() || value;
            }
        },
        NOT {
            @Override
            boolean compute(boolean value, Stack<Boolean> operands) {
                return !value;
            }
        },
        OPEN;

        boolean compute(boolean value, Stack<Boolean> operands) {
            return value;
        }
    }
}
