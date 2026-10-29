package org.taumc.celeritas.impl.compat.citnbt;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class CitRanges {
    private static final String NUMBER = "(?:\\(-?\\d+\\)|\\d+)";
    private static final Pattern TOKEN = Pattern.compile("(" + NUMBER + ")?(?:-(" + NUMBER + ")?)?");
    private final long[] bounds;

    private CitRanges(long[] bounds) {
        this.bounds = bounds;
    }

    static CitRanges parse(String value, String property, long minimum, long maximum) {
        List<long[]> ranges = new ArrayList<>();
        for (String token : value.trim().split("\\s+")) {
            Matcher matcher = TOKEN.matcher(token);
            if (!matcher.matches() || token.isEmpty() || token.equals("-")) {
                throw invalid(property, value);
            }
            try {
                String first = matcher.group(1);
                String second = matcher.group(2);
                boolean interval = token.indexOf('-', token.startsWith("(") ? token.indexOf(')') + 1 : 0) >= 0;
                long low = first == null ? minimum : number(first);
                long high = interval ? (second == null ? maximum : number(second)) : low;
                if (low < minimum || high > maximum || low > high) throw invalid(property, value);
                ranges.add(new long[]{low, high});
            } catch (NumberFormatException exception) {
                throw invalid(property, value);
            }
        }
        ranges.sort(Comparator.comparingLong(range -> range[0]));
        List<long[]> merged = new ArrayList<>();
        for (long[] range : ranges) {
            if (!merged.isEmpty() && range[0] <= merged.get(merged.size() - 1)[1]) {
                long[] previous = merged.get(merged.size() - 1);
                previous[1] = Math.max(previous[1], range[1]);
            } else {
                merged.add(range);
            }
        }
        long[] bounds = new long[merged.size() * 2];
        for (int index = 0; index < merged.size(); index++) {
            bounds[index * 2] = merged.get(index)[0];
            bounds[index * 2 + 1] = merged.get(index)[1];
        }
        return new CitRanges(bounds);
    }

    boolean contains(long value) {
        for (int index = 0; index < this.bounds.length; index += 2) {
            if (value < this.bounds[index]) return false;
            if (value <= this.bounds[index + 1]) return true;
        }
        return false;
    }

    private static long number(String value) {
        return Long.parseLong(value.startsWith("(") ? value.substring(1, value.length() - 1) : value);
    }

    private static IllegalArgumentException invalid(String property, String value) {
        return new IllegalArgumentException("Invalid " + property + " range '" + value + "'; expected values or inclusive ranges such as 1 3-5 8- (negative values use parentheses)");
    }
}
