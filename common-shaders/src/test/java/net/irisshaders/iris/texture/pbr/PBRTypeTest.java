package net.irisshaders.iris.texture.pbr;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PBRTypeTest {
    @Test
    void configuredEmissionDoesNotHideAuthoredMaterials() {
        var files = Set.of("armor/iron_e.png", "armor/iron_n.png", "armor/iron_s.png");
        assertFalse(PBRType.hasDirectionalSiblings("armor/iron_s.png", "_e", files::contains));
        assertFalse(PBRType.hasDirectionalSiblings("armor/iron_n.png", "_e", files::contains));
    }

    @Test
    void independentEmissionSurvivesDirectionalMaterialNames() {
        var files = Set.of("panel.png", "panel_w.png", "panel_glow.png");
        boolean directional = PBRType.hasDirectionalSiblings("panel_s.png", "_glow", files::contains);
        assertTrue(PBRType.SPECULAR.canUseEmission("_glow", directional));
        assertFalse(PBRType.NORMAL.canUseEmission("_glow", directional));
        assertFalse(PBRType.SPECULAR.canUseEmission("_e", directional));
        assertFalse(PBRType.SPECULAR.canUseEmission(null, directional));
    }

    @Test
    void explicitShaderTexturesDoNotRequireANonexistentBase() {
        var files = Set.of("panel_s.png", "panel_e.png", "wall_n", "wall_e");
        assertTrue(PBRType.useDirectResource("panel_s.png", "_e", files::contains));
        assertTrue(PBRType.useDirectResource("wall_n", "_e", files::contains));
        assertFalse(PBRType.useDirectResource("panel_s.png", "_e",
                Set.of("panel.png", "panel_s.png", "panel_e.png")::contains));
        assertFalse(PBRType.useDirectResource("atlas_s.png", "_e", Set.<String>of()::contains));
    }

    @Test
    void otherCompassSiblingsStillIdentifyDirectionalTextures() {
        var files = Set.of("panel_e.png", "panel_w.png", "panel_s.png");
        assertTrue(PBRType.hasDirectionalSiblings("panel_s.png", "_e", files::contains));
        assertTrue(PBRType.hasDirectionalSiblings("panel_s.png", "_w", files::contains));
        assertTrue(PBRType.hasDirectionalSiblings("panel_s.png", null, "panel_e.png"::equals));
        assertTrue(PBRType.hasDirectionalSiblings("panel_s.png", "_glow", "panel_e.png"::equals));
    }
}
