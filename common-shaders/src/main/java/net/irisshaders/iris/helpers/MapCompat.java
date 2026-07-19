package net.irisshaders.iris.helpers;

import java.util.Map;
import java.util.function.Supplier;

public final class MapCompat {
	private MapCompat() {
	}

	public static <K, V> V getOrCreate(Map<K, V> map, K key, Supplier<? extends V> supplier) {
		V value = map.get(key);

		if (value == null) {
			value = supplier.get();
			map.put(key, value);
		}

		return value;
	}
}
