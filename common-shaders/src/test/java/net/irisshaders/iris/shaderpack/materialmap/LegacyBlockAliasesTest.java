// SPDX-License-Identifier: LGPL-3.0-only
package net.irisshaders.iris.shaderpack.materialmap;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class LegacyBlockAliasesTest {
    private List<LegacyBlockAliases.Target> resolve(String name, Map<String, String> predicates) {
        return LegacyBlockAliases.resolve("minecraft", name, predicates);
    }

    @Test
    void baseAndFlattenedVariantsHaveDisjointStateAssignmentsInEitherOrder() {
        for (var entry : Map.of("sand", "red_sand", "stone", "granite", "dirt", "podzol",
                "prismarine", "dark_prismarine").entrySet()) {
            String base = entry.getKey();
            String variant = entry.getValue();
            assertEquals(base, LegacyBlockAliases.variantFamily("minecraft", variant));
            var ordinary = LegacyBlockAliases.resolveBaseVariant("minecraft", base, Map.of(), false,
                    java.util.Set.of(base)).getFirst();
            var special = resolve(variant, Map.of()).getFirst();
            for (var order : List.of(List.of(ordinary, special), List.of(special, ordinary))) {
                Map<String, Integer> assigned = new java.util.HashMap<>();
                for (var target : order) {
                    for (String state : List.of(ordinary.properties().get("variant"), special.properties().get("variant"))) {
                        if (target.properties().get("variant").equals(state)) {
                            assigned.putIfAbsent(state, target.equals(ordinary) ? 10 : 20);
                        }
                    }
                }
                assertEquals(10, assigned.get(ordinary.properties().get("variant")));
                assertEquals(20, assigned.get(special.properties().get("variant")));
            }
        }
    }

    @Test
    void explicitLegacyMappingsAndUnexpandedFamiliesRemainNative() {
        assertNull(LegacyBlockAliases.resolveBaseVariant("minecraft", "sand", Map.of(), true, java.util.Set.of("sand")));
        assertNull(LegacyBlockAliases.resolveBaseVariant("minecraft", "sand", Map.of("variant", "red_sand"), false, java.util.Set.of("sand")));
        assertNull(LegacyBlockAliases.resolveBaseVariant("minecraft", "sand", Map.of(), false, java.util.Set.of()));
        assertNull(LegacyBlockAliases.resolveBaseVariant("example", "sand", Map.of(), false, java.util.Set.of("sand")));
        assertNull(LegacyBlockAliases.variantFamily("example", "red_sand"));
    }

    @Test
    void allColorFamiliesKeepTheirDistinctLegacyStates() {
        for (String color : List.of("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
                "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")) {
            for (String family : List.of("stained_glass", "stained_glass_pane", "wool", "carpet",
                    "terracotta", "concrete", "concrete_powder")) {
                var targets = resolve(color + "_" + family, Map.of());
                assertEquals(1, targets.size());
                assertEquals(family.equals("terracotta") ? "stained_hardened_clay" : family, targets.getFirst().name());
                assertEquals(Map.of("color", color.equals("light_gray") ? "silver" : color), targets.getFirst().properties());
            }
        }
    }

    @Test
    void dirtPathUsesLegacyGrassPathWithoutChangingExplicitOrModdedNames() {
        assertEquals(List.of(new LegacyBlockAliases.Target("grass_path", Map.of())),
                resolve("dirt_path", Map.of()));
        assertNull(resolve("grass_path", Map.of()));
        assertNull(LegacyBlockAliases.resolve("example", "dirt_path", Map.of()));
    }

    @Test
    void unsupportedAndModdedNamesAreNotGuessed() {
        assertNull(resolve("crimson_planks", Map.of()));
        assertNull(resolve("stripped_oak_log", Map.of()));
        assertNull(resolve("blue_bed", Map.of()));
        assertNull(LegacyBlockAliases.resolve("example", "red_wool", Map.of()));
    }

    @Test
    void contradictoryAndWaterloggedStatesDoNotWidenMappings() {
        assertTrue(resolve("red_wool", Map.of("color", "blue")).isEmpty());
        assertTrue(resolve("red_stained_glass_pane", Map.of("waterlogged", "true")).isEmpty());
        var dry = resolve("red_stained_glass_pane", Map.of("waterlogged", "false", "north", "true")).getFirst();
        assertEquals(Map.of("color", "red", "north", "true"), dry.properties());
    }

    @Test
    void litAndUnlitBlocksRemainSeparate() {
        for (String name : List.of("furnace", "redstone_lamp", "redstone_ore", "redstone_torch")) {
            var lit = resolve(name, Map.of("lit", "true")).getFirst();
            var unlit = resolve(name, Map.of("lit", "false")).getFirst();
            assertEquals(name.equals("redstone_torch") ? name : "lit_" + name, lit.name());
            assertEquals(name.equals("redstone_torch") ? "unlit_redstone_torch" : name, unlit.name());
            assertEquals(Map.of(), lit.properties());
            assertEquals(2, resolve(name, Map.of()).size());
            assertTrue(resolve(name, Map.of("lit", "invalid")).isEmpty());
        }
        assertEquals(Map.of("facing", "north"), resolve("furnace", Map.of("lit", "true", "facing", "north")).getFirst().properties());
    }

    @Test
    void variantsPreserveAdditionalPredicates() {
        assertEquals(new LegacyBlockAliases.Target("log2", Map.of("variant", "dark_oak", "axis", "z")),
                resolve("dark_oak_log", Map.of("axis", "z")).getFirst());
        assertEquals(Map.of("variant", "oak", "axis", "none"), resolve("oak_wood", Map.of()).getFirst().properties());
        assertTrue(resolve("oak_wood", Map.of("axis", "y")).isEmpty());
        assertEquals(new LegacyBlockAliases.Target("sapling", Map.of("type", "spruce", "stage", "1")),
                resolve("spruce_sapling", Map.of("stage", "1")).getFirst());
        assertEquals(new LegacyBlockAliases.Target("stone", Map.of("variant", "smooth_granite")), resolve("polished_granite", Map.of()).getFirst());
        assertEquals(new LegacyBlockAliases.Target("red_flower", Map.of("type", "houstonia")), resolve("azure_bluet", Map.of()).getFirst());
    }
}
