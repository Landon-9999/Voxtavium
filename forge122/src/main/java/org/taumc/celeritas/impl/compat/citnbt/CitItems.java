package org.taumc.celeritas.impl.compat.citnbt;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

final class CitItems {
    private CitItems() {
    }

    static <T> Set<T> parse(String value, Function<String, T> resolve, Supplier<Iterable<T>> registered, ToIntFunction<T> id) {
        if (value.trim().isEmpty()) throw new IllegalArgumentException("items/matchItems must not be empty");
        Set<T> items = new LinkedHashSet<>();
        for (String token : value.trim().split("\\s+")) {
            if (token.matches("(?:\\d+-\\d*|-\\d+)")) {
                CitRanges range = CitRanges.parse(token, "items", 0, Integer.MAX_VALUE);
                for (T item : registered.get()) {
                    if (range.contains(id.applyAsInt(item))) items.add(item);
                }
            } else {
                T item = resolve.apply(token);
                if (item != null) items.add(item);
            }
        }
        if (items.isEmpty()) throw new IllegalArgumentException("No registered items matched items/matchItems: '" + value + "'");
        return Collections.unmodifiableSet(items);
    }
}
