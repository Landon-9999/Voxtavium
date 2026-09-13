// SPDX-License-Identifier: LGPL-3.0-only
package net.irisshaders.iris.shaderpack.materialmap;

import java.util.Properties;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LegacyBlockMapCompatibilityTest {
    private Properties legacy() {
        Properties result = new Properties();
        result.setProperty("block.10500", "minecraft:leaves minecraft:leaves2");
        result.setProperty("block.15100", "minecraft:magma minecraft:glowstone minecraft:sea_lantern");
        result.setProperty("block.20100", "minecraft:glass minecraft:stained_glass");
        return result;
    }

    private Properties modern() {
        Properties result = new Properties();
        result.setProperty("block.25099", "minecraft:stone minecraft:oak_log");
        result.setProperty("block.15114", "minecraft:glowstone minecraft:redstone_lamp:lit=true");
        result.setProperty("block.15039", "minecraft:torch minecraft:wall_torch");
        return result;
    }

    @Test
    void grassNormalizationReachesOrderedParserViewWithoutChangingTerrainOrSource() {
        Properties source = new net.irisshaders.iris.shaderpack.option.OrderBackedProperties();
        source.setProperty("block.10000", "minecraft:grass grass minecraft:grass:snowy=false minecraft:short_grass");
        source.setProperty("block.25099", "minecraft:grass_block minecraft:tall_grass example:grass");
        source.setProperty("layer.cutout", "minecraft:grass");
        Properties normalized = LegacyBlockMapCompatibility.normalizeModernPlantNames(source);
        java.util.Map<Object, Object> parsed = new java.util.LinkedHashMap<>();
        normalized.forEach(parsed::put);
        assertEquals("minecraft:short_grass minecraft:short_grass minecraft:short_grass:snowy=false minecraft:short_grass",
                parsed.get("block.10000"));
        assertEquals(source.getProperty("block.25099"), parsed.get("block.25099"));
        assertEquals("minecraft:grass", parsed.get("layer.cutout"));
        assertEquals(java.util.List.of("block.10000", "block.25099", "layer.cutout"), new java.util.ArrayList<>(parsed.keySet()));
        assertTrue(source.getProperty("block.10000").startsWith("minecraft:grass "));
        assertEquals(parsed.get("block.10000"), normalized.getProperty("block.10000"));
    }

    @Test
    void incompleteBslSchemaSelectsCompleteModernSchema() {
        assertTrue(LegacyBlockMapCompatibility.needsColoredLightMap(legacy(), modern()));
    }

    @Test
    void alreadyColoredLegacyMappingsArePreserved() {
        Properties legacy = legacy();
        legacy.setProperty("block.15039", "minecraft:torch");
        assertFalse(LegacyBlockMapCompatibility.isIncompleteLegacyMap(legacy));
    }

    @Test
    void unrelatedAndIncompleteModernMapsAreNotSelected() {
        assertFalse(LegacyBlockMapCompatibility.needsColoredLightMap(new Properties(), modern()));
        Properties modern = modern();
        modern.remove("block.25099");
        assertFalse(LegacyBlockMapCompatibility.needsColoredLightMap(legacy(), modern));
        modern = modern();
        modern.setProperty("block.15039", "example:minecraft:torch minecraft:torchflower");
        assertFalse(LegacyBlockMapCompatibility.needsColoredLightMap(legacy(), modern));
    }
}
