// SPDX-License-Identifier: LGPL-3.0-only
package net.irisshaders.iris.shaderpack.materialmap;

import net.irisshaders.iris.shaderpack.option.OrderBackedProperties;

import java.util.Arrays;
import java.util.Properties;

public final class LegacyBlockMapCompatibility {
    private LegacyBlockMapCompatibility() {
    }

    public static boolean needsColoredLightMap(Properties legacy, Properties modern) {
        return isIncompleteLegacyMap(legacy)
                && contains(modern, "block.25099", "minecraft:stone")
                && contains(modern, "block.25099", "minecraft:oak_log")
                && contains(modern, "block.15114", "minecraft:glowstone")
                && contains(modern, "block.15039", "minecraft:torch");
    }

    public static boolean isIncompleteLegacyMap(Properties legacy) {
        if (!contains(legacy, "block.10500", "minecraft:leaves")
                || !contains(legacy, "block.15100", "minecraft:glowstone")
                || !contains(legacy, "block.20100", "minecraft:stained_glass")) {
            return false;
        }
        for (String key : legacy.stringPropertyNames()) {
            if (!key.startsWith("block.")) {
                continue;
            }
            try {
                if (Integer.parseInt(key.substring(6)) % 100 != 0) {
                    return false;
                }
            } catch (NumberFormatException ignored) {
                return false;
            }
        }
        return true;
    }

    public static Properties normalizeModernPlantNames(Properties source) {
        Properties normalized = new OrderBackedProperties();
        source.forEach((key, value) -> normalized.put(key, key.toString().startsWith("block.")
                ? value.toString().replaceAll("(?<!\\S)(?:minecraft:)?grass(?=[:\\s]|$)", "minecraft:short_grass") : value));
        return normalized;
    }

    private static boolean contains(Properties properties, String key, String token) {
        return Arrays.asList(properties.getProperty(key, "").split("\\s+")).contains(token);
    }
}
