package net.irisshaders.iris.pipeline;

import net.irisshaders.iris.shaderpack.preprocessor.JcppProcessor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static net.irisshaders.iris.pipeline.SodiumTerrainPipeline.maySamplePreTranslucentShadowDepth;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TerrainShadowDepthTest {
    @Test
    void legacyShadowChangesMeaningAcrossStagesOfTheSameProgram() {
        String vertex = "uniform sampler2D shadow;";
        String fragment = "uniform sampler2D watershadow;";
        assertFalse(maySamplePreTranslucentShadowDepth(List.of(vertex)));
        assertFalse(maySamplePreTranslucentShadowDepth(List.of(fragment)));
        assertTrue(maySamplePreTranslucentShadowDepth(List.of(vertex, fragment)));
        assertTrue(maySamplePreTranslucentShadowDepth(List.of(fragment, vertex)));
    }

    @Test
    void lazyTerrainCanFirstReadTheSnapshotThroughAMacroOrHardwareSampler() {
        String preprocessed = JcppProcessor.glslPreprocessSource("""
                #define TERRAIN_SHADOW shadowtex1
                uniform sampler2D TERRAIN_SHADOW;
                """, List.of());
        assertTrue(maySamplePreTranslucentShadowDepth(List.of(preprocessed)));
        assertTrue(maySamplePreTranslucentShadowDepth(List.of("uniform sampler2DShadow shadowtex1HW;")));
    }

    @Test
    void configuringSecondaryFilteringDoesNotReadTheSnapshot() {
        assertFalse(maySamplePreTranslucentShadowDepth(List.of("""
                const bool shadowtex1Mipmap = true;
                const bool shadowtex1Nearest = true;
                uniform sampler2D shadowtex0;
                uniform sampler2D shadowcolor0;
                """)));
    }
}
