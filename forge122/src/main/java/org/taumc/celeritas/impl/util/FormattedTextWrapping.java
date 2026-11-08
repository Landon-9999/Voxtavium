package org.taumc.celeritas.impl.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

public final class FormattedTextWrapping {
    private static final int COLOR_PRESENT = 1 << 4;
    private static final int BOLD = 1 << 6;

    private FormattedTextWrapping() {
    }

    public static List<String> wrap(String text, int width, IntUnaryOperator glyphWidth) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        int state = 0;
        while (true) {
            int initialState = state;
            int position = start;
            int lastSpace = -1;
            int spaceState = 0;
            long lineWidth = 0;
            boolean hasGlyph = false;
            while (position < text.length()) {
                char character = text.charAt(position);
                if (character == '\n' || character == '\r') {
                    addLine(lines, text, start, position, initialState);
                    start = position + 1;
                    if (character == '\r' && start < text.length() && text.charAt(start) == '\n') {
                        start++;
                    }
                    break;
                }
                if (character == '\u00a7' && position + 1 < text.length()) {
                    int format = formatCode(text.charAt(position + 1));
                    if (format >= 0) {
                        state = applyFormat(state, format);
                        position += 2;
                        continue;
                    }
                }
                int codePoint = text.codePointAt(position);
                long advance = glyphWidth.applyAsInt(codePoint);
                if (advance != 0 && (state & BOLD) != 0) {
                    advance++;
                }
                if (codePoint == ' ' && hasGlyph) {
                    lastSpace = position;
                    spaceState = state;
                }
                if (advance > 0 && lineWidth + advance > width && hasGlyph) {
                    if (lastSpace >= 0) {
                        addLine(lines, text, start, lastSpace, initialState);
                        start = lastSpace + 1;
                        state = spaceState;
                    } else {
                        addLine(lines, text, start, position, initialState);
                        start = position;
                    }
                    if (start == text.length()) {
                        return lines;
                    }
                    break;
                }
                lineWidth += advance;
                hasGlyph = true;
                position += Character.charCount(codePoint);
            }
            if (position == text.length()) {
                addLine(lines, text, start, position, initialState);
                return lines;
            }
        }
    }

    private static void addLine(List<String> lines, String text, int start, int end, int state) {
        if (start == end || state == 0) {
            lines.add(text.substring(start, end));
            return;
        }
        StringBuilder line = new StringBuilder(end - start + 12);
        if ((state & COLOR_PRESENT) != 0) {
            line.append('\u00a7').append("0123456789abcdef".charAt(state & 15));
        }
        for (int style = 0; style < 5; style++) {
            if ((state & (1 << (style + 5))) != 0) {
                line.append('\u00a7').append((char) ('k' + style));
            }
        }
        lines.add(line.append(text, start, end).toString());
    }

    private static int formatCode(char character) {
        char lower = character >= 'A' && character <= 'Z' ? (char) (character + ('a' - 'A')) : character;
        if (lower >= '0' && lower <= '9') {
            return lower - '0';
        }
        if (lower >= 'a' && lower <= 'f') {
            return lower - 'a' + 10;
        }
        if (lower >= 'k' && lower <= 'o') {
            return lower - 'k' + 16;
        }
        return lower == 'r' ? 21 : -1;
    }

    private static int applyFormat(int state, int format) {
        if (format < 16) {
            return COLOR_PRESENT | format;
        }
        return format < 21 ? state | (1 << (format - 16 + 5)) : 0;
    }
}
