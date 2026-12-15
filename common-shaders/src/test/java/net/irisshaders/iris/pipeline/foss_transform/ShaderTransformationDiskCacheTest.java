package net.irisshaders.iris.pipeline.foss_transform;

import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.blending.AlphaTestFunction;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.gl.texture.TextureType;
import net.irisshaders.iris.helpers.Tri;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.pipeline.transform.parameter.DHParameters;
import net.irisshaders.iris.pipeline.transform.parameter.Parameters;
import net.irisshaders.iris.pipeline.transform.parameter.SodiumParameters;
import net.irisshaders.iris.pipeline.transform.parameter.TextureStageParameters;
import net.irisshaders.iris.pipeline.transform.parameter.VanillaParameters;
import net.irisshaders.iris.shaderpack.texture.TextureStage;
import org.embeddedt.embeddium.impl.gl.shader.ShaderType;
import org.embeddedt.embeddium.impl.gl.attribute.GlVertexFormat;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexEncoder;
import org.embeddedt.embeddium.impl.render.chunk.vertex.format.ChunkVertexType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.DeflaterOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ShaderTransformationDiskCacheTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void transformedSourcesSurviveSeparateInstancesAndMapInsertionOrders() throws IOException {
        Path root = temporaryDirectory.resolve("cache");
        Map<ShaderType, String> sources = new LinkedHashMap<>();
        sources.put(ShaderType.VERTEX, source(1));
        sources.put(ShaderType.FRAGMENT, source(2));
        Map<ShaderType, String> output = new LinkedHashMap<>();
        output.put(ShaderType.FRAGMENT, source(20));
        output.put(ShaderType.VERTEX, source(10));
        var first = key(Patch.VANILLA, sources, vanilla());
        AtomicInteger calls = new AtomicInteger();

        assertEquals(output, cache(root, "implementation").getOrTransform(first, () -> {
            calls.incrementAndGet();
            return output;
        }));
        assertFalse(entries(root.resolve("implementation")).isEmpty());

        Map<ShaderType, String> reordered = new LinkedHashMap<>();
        reordered.put(ShaderType.FRAGMENT, source(2));
        reordered.put(ShaderType.VERTEX, source(1));
        assertEquals(output, cache(root, "implementation").getOrTransform(
                key(Patch.VANILLA, reordered, vanilla()), () -> {
                    calls.incrementAndGet();
                    throw new AssertionError("A new instance must load transformed GLSL from disk");
                }));
        assertEquals(1, calls.get());
    }

    @Test
    void sourcesStagesPatchesAndImplementationFingerprintsInvalidateIndependently() {
        Path root = temporaryDirectory.resolve("cache");
        var baseline = key(Patch.VANILLA, Map.of(ShaderType.VERTEX, source(1)), vanilla());
        assertMissThenHit(root, "implementation-a", baseline, 10);
        assertMissThenHit(root, "implementation-a",
                key(Patch.VANILLA, Map.of(ShaderType.VERTEX, source(2)), vanilla()), 20);
        assertMissThenHit(root, "implementation-a",
                key(Patch.VANILLA, Map.of(ShaderType.FRAGMENT, source(1)), vanilla()), 30);
        assertMissThenHit(root, "implementation-a",
                key(Patch.VANILLA, Map.of(ShaderType.VERTEX, source(1), ShaderType.FRAGMENT, source(2)), vanilla()), 40);
        assertMissThenHit(root, "implementation-a",
                key(Patch.COMPOSITE, baseline.inputs(), vanilla()), 50);
        assertMissThenHit(root, "implementation-a",
                key(Patch.VANILLA, baseline.inputs(), vanilla(Patch.COMPOSITE, textures(), AlphaTest.ALWAYS,
                        false, false, inputs(-1), false, false)), 60);
        assertMissThenHit(root, "implementation-b", baseline, 70);
        assertHit(root, "implementation-a", baseline, transformed(baseline, 10));
    }

    @Test
    void vanillaSemanticOptionsAndConcreteParameterTypeInvalidate() {
        Path root = temporaryDirectory.resolve("cache");
        Map<ShaderType, String> sources = Map.of(ShaderType.VERTEX, source(1));
        var baseline = key(Patch.VANILLA, sources, vanilla());
        assertMissThenHit(root, "implementation", baseline, 10);
        List<Parameters> variants = new ArrayList<>();
        variants.add(vanilla(Patch.VANILLA, textures(), AlphaTest.ALWAYS, true, false, inputs(-1), false, false));
        variants.add(vanilla(Patch.VANILLA, textures(), AlphaTest.ALWAYS, false, true, inputs(-1), false, false));
        variants.add(vanilla(Patch.VANILLA, textures(), AlphaTest.ALWAYS, false, false, inputs(-1), true, false));
        variants.add(vanilla(Patch.VANILLA, textures(), AlphaTest.ALWAYS, false, false, inputs(-1), false, true));
        variants.add(vanilla(Patch.VANILLA, textures(), new AlphaTest(AlphaTestFunction.GREATER, 0.1f),
                false, false, inputs(-1), false, false));
        variants.add(vanilla(Patch.VANILLA, textures(), new AlphaTest(AlphaTestFunction.GREATER, 0.5f),
                false, false, inputs(-1), false, false));
        variants.add(vanilla(Patch.VANILLA, textures(), new AlphaTest(AlphaTestFunction.LESS, 0.1f),
                false, false, inputs(-1), false, false));
        for (int attribute = 0; attribute < 8; attribute++) {
            variants.add(vanilla(Patch.VANILLA, textures(), AlphaTest.ALWAYS,
                    false, false, inputs(attribute), false, false));
        }
        variants.add(new DerivedVanillaParameters());
        int marker = 20;
        for (Parameters parameters : variants) {
            assertMissThenHit(root, "implementation", key(Patch.VANILLA, sources, parameters), marker++);
        }
        assertHit(root, "implementation", baseline, transformed(baseline, 10));
    }

    @Test
    void distantTerrainPassInvalidatesAndScratchStageDoesNot() {
        Path root = temporaryDirectory.resolve("cache");
        Map<ShaderType, String> sources = Map.of(ShaderType.VERTEX, source(1));
        var opaque = key(Patch.DH_TERRAIN, sources, new DHParameters(Patch.DH_TERRAIN, textures(), false));
        var translucent = key(Patch.DH_TERRAIN, sources, new DHParameters(Patch.DH_TERRAIN, textures(), true));
        assertNotEquals(opaque, translucent);
        assertMissThenHit(root, "implementation", opaque, 10);
        assertMissThenHit(root, "implementation", translucent, 20);
        var parameters = vanilla();
        parameters.type = ShaderType.VERTEX;
        var first = key(Patch.VANILLA, sources, parameters);
        Map<ShaderType, String> expected = transformed(first, 30);
        assertEquals(expected, cache(root, "implementation").getOrTransform(first, () -> {
            parameters.type = ShaderType.FRAGMENT;
            return expected;
        }));
        assertEquals(ShaderType.FRAGMENT, parameters.type);
        for (ShaderType scratch : new ShaderType[]{null, ShaderType.VERTEX, ShaderType.FRAGMENT}) {
            var fresh = vanilla();
            fresh.type = scratch;
            assertHit(root, "implementation", key(Patch.VANILLA, sources, fresh), expected);
            assertEquals(scratch, fresh.type);
        }
    }

    @Test
    void textureMapOrderIsIrrelevantButEveryTextureMappingComponentMatters() {
        Path root = temporaryDirectory.resolve("cache");
        Map<ShaderType, String> sources = Map.of(ShaderType.VERTEX, source(1));
        var firstTexture = new Tri<>("gtexture", TextureType.TEXTURE_2D, TextureStage.GBUFFERS_AND_SHADOW);
        var secondTexture = new Tri<>("lightmap", TextureType.TEXTURE_2D, TextureStage.GBUFFERS_AND_SHADOW);
        var ordered = textures();
        ordered.put(firstTexture, "iris_texture");
        ordered.put(secondTexture, "iris_lightmap");
        var baseline = textureKey(sources, ordered);
        assertMissThenHit(root, "implementation", baseline, 10);
        var reversed = textures();
        reversed.put(secondTexture, "iris_lightmap");
        reversed.put(firstTexture, "iris_texture");
        assertHit(root, "implementation", textureKey(sources, reversed), transformed(baseline, 10));

        List<Tri<String, TextureType, TextureStage>> changedKeys = List.of(
                new Tri<>("other", TextureType.TEXTURE_2D, TextureStage.GBUFFERS_AND_SHADOW),
                new Tri<>("gtexture", TextureType.TEXTURE_3D, TextureStage.GBUFFERS_AND_SHADOW),
                new Tri<>("gtexture", TextureType.TEXTURE_2D, TextureStage.COMPOSITE_AND_FINAL));
        int marker = 20;
        for (var changed : changedKeys) {
            var mapping = textures();
            mapping.put(changed, "iris_texture");
            mapping.put(secondTexture, "iris_lightmap");
            assertMissThenHit(root, "implementation", textureKey(sources, mapping), marker++);
        }
        var changedValue = textures();
        changedValue.putAll(ordered);
        changedValue.put(firstTexture, "different_sampler");
        assertMissThenHit(root, "implementation", textureKey(sources, changedValue), marker++);
        var removedEntry = textures();
        removedEntry.put(firstTexture, "iris_texture");
        assertMissThenHit(root, "implementation", textureKey(sources, removedEntry), marker);
    }

    @Test
    void textureStagesAndTerrainVertexDefinesInvalidate() {
        Path root = temporaryDirectory.resolve("cache");
        Map<ShaderType, String> sources = Map.of(ShaderType.VERTEX, source(1));
        assertMissThenHit(root, "implementation", key(Patch.COMPOSITE, sources,
                new TextureStageParameters(Patch.COMPOSITE, TextureStage.COMPOSITE_AND_FINAL, textures())), 10);
        assertMissThenHit(root, "implementation", key(Patch.COMPOSITE, sources,
                new TextureStageParameters(Patch.COMPOSITE, TextureStage.GBUFFERS_AND_SHADOW, textures())), 20);
        var firstDefines = new LinkedHashMap<String, String>();
        firstDefines.put("VERT_POS_SCALE", "1.0");
        firstDefines.put("VERT_TEX_SCALE", "0.5");
        var first = key(Patch.SODIUM, sources, new SodiumParameters(Patch.SODIUM, textures(),
                AlphaTest.ALWAYS, inputs(-1), new TestVertexType(firstDefines)));
        assertMissThenHit(root, "implementation", first, 30);
        var reordered = new LinkedHashMap<String, String>();
        reordered.put("VERT_TEX_SCALE", "0.5");
        reordered.put("VERT_POS_SCALE", "1.0");
        assertHit(root, "implementation", key(Patch.SODIUM, sources,
                new SodiumParameters(Patch.SODIUM, textures(), AlphaTest.ALWAYS, inputs(-1),
                        new TestVertexType(reordered))), transformed(first, 30));
        reordered.put("VERT_POS_SCALE", "2.0");
        assertMissThenHit(root, "implementation", key(Patch.SODIUM, sources,
                new SodiumParameters(Patch.SODIUM, textures(), AlphaTest.ALWAYS, inputs(-1),
                        new TestVertexType(reordered))), 40);
    }

    @Test
    void corruptCompressedEntriesAndInvalidStageMapsRegenerate() throws IOException {
        var key = key(Patch.VANILLA, Map.of(ShaderType.VERTEX, source(1), ShaderType.FRAGMENT, source(2)), vanilla());
        byte[] valid = compressed("{\"VERTEX\":\"vertex\",\"FRAGMENT\":\"fragment\"}");
        List<byte[]> corruptions = List.of(
                new byte[]{1, 2, 3, 4},
                Arrays.copyOf(valid, valid.length / 2),
                Arrays.copyOf(valid, valid.length - 2),
                compressed("{"),
                compressed("null"),
                compressed("{}"),
                compressed("{\"NOT_A_STAGE\":\"source\"}"),
                compressed("{\"COMPUTE\":\"source\"}"),
                compressed("{\"VERTEX\":\"source\"}"),
                compressed("{\"VERTEX\":\"source\",\"FRAGMENT\":null}"),
                compressed("{\"VERTEX\":\"source\",\"FRAGMENT\":42}"),
                compressed("{\"VERTEX\":\"source\",\"FRAGMENT\":\"  \"}"),
                compressed("{\"VERTEX\":\"source\",\"FRAGMENT\":\"source\",\"COMPUTE\":\"source\"}"));
        for (int index = 0; index < corruptions.size(); index++) {
            Path root = temporaryDirectory.resolve("corrupt-" + index);
            Map<ShaderType, String> original = transformed(key, 10);
            assertEquals(original, cache(root, "implementation").getOrTransform(key, () -> original));
            List<Path> files = entries(root.resolve("implementation"));
            assertEquals(1, files.size());
            Files.write(files.get(0), corruptions.get(index));
            assertMissThenHit(root, "implementation", key, 20 + index);
        }
    }

    @Test
    void unwritableCacheStillSuppliesTransformedSources() throws IOException {
        Path root = temporaryDirectory.resolve("not-a-directory");
        Files.writeString(root, "occupied");
        var key = key(Patch.VANILLA, Map.of(ShaderType.VERTEX, source(1)), vanilla());
        AtomicInteger calls = new AtomicInteger();
        for (int marker = 10; marker < 12; marker++) {
            Map<ShaderType, String> expected = transformed(key, marker);
            assertEquals(expected, cache(root, "implementation").getOrTransform(key, () -> {
                calls.incrementAndGet();
                return expected;
            }));
        }
        assertEquals(2, calls.get());
        assertEquals("occupied", Files.readString(root));
    }

    @Test
    void failedTransformsPropagateAndNullResultsAreNotCached() {
        Path root = temporaryDirectory.resolve("cache");
        var key = key(Patch.VANILLA, Map.of(ShaderType.VERTEX, source(1)), vanilla());
        IllegalStateException failure = new IllegalStateException("transformation failed");
        AtomicInteger calls = new AtomicInteger();
        for (int attempt = 0; attempt < 2; attempt++) {
            assertSame(failure, assertThrows(IllegalStateException.class,
                    () -> cache(root, "implementation").getOrTransform(key, () -> {
                        calls.incrementAndGet();
                        throw failure;
                    })));
        }
        assertEquals(2, calls.get());
        assertNull(cache(root, "implementation").getOrTransform(key, () -> null));
        assertNull(cache(root, "implementation").getOrTransform(key, () -> null));
        assertMissThenHit(root, "implementation", key, 10);
    }

    @Test
    void fingerprintsTrackClassAndResourceContentsAndNamesNotTreeLocationsOrCreationOrder() throws IOException {
        Path first = Files.createDirectories(temporaryDirectory.resolve("first"));
        Path relocated = Files.createDirectories(temporaryDirectory.resolve("relocated"));
        Path firstClass = first.resolve("classes/Transformer.class");
        Path firstResource = first.resolve("resources/patch.glsl");
        Path relocatedClass = relocated.resolve("classes/Transformer.class");
        Path relocatedResource = relocated.resolve("resources/patch.glsl");
        Files.createDirectories(firstClass.getParent());
        Files.createDirectories(firstResource.getParent());
        Files.createDirectories(relocatedClass.getParent());
        Files.createDirectories(relocatedResource.getParent());
        Files.writeString(firstClass, "class bytes");
        Files.writeString(firstResource, source(1));
        Files.writeString(relocatedResource, source(1));
        Files.writeString(relocatedClass, "class bytes");
        String original = ShaderTransformationDiskCache.fingerprint(List.of(first));
        assertEquals(original, ShaderTransformationDiskCache.fingerprint(List.of(first)));
        assertEquals(original, ShaderTransformationDiskCache.fingerprint(List.of(relocated)));

        Files.writeString(firstClass, "edited class bytes");
        assertNotEquals(original, ShaderTransformationDiskCache.fingerprint(List.of(first)));
        Files.writeString(firstClass, "class bytes");
        Files.writeString(firstResource, source(2));
        assertNotEquals(original, ShaderTransformationDiskCache.fingerprint(List.of(first)));
        Files.writeString(firstResource, source(1));
        Files.move(firstResource, firstResource.resolveSibling("renamed.glsl"));
        assertNotEquals(original, ShaderTransformationDiskCache.fingerprint(List.of(first)));
    }

    @Test
    void fingerprintsTrackFileOriginContentsWithoutAbsolutePaths() throws IOException {
        Path first = Files.createDirectories(temporaryDirectory.resolve("one")).resolve("transformer.jar");
        Path relocated = Files.createDirectories(temporaryDirectory.resolve("two")).resolve("transformer.jar");
        Files.write(first, new byte[]{1, 2, 3});
        Files.write(relocated, new byte[]{1, 2, 3});
        String original = ShaderTransformationDiskCache.fingerprint(List.of(first));
        assertEquals(original, ShaderTransformationDiskCache.fingerprint(List.of(relocated)));
        Files.write(first, new byte[]{1, 2, 4});
        assertNotEquals(original, ShaderTransformationDiskCache.fingerprint(List.of(first)));
    }

    private static ShaderTransformationDiskCache cache(Path root, String fingerprint) {
        return new ShaderTransformationDiskCache(root, fingerprint);
    }

    private static void assertMissThenHit(Path root, String fingerprint, ShaderTransformer.TransformKey<?> key, int marker) {
        Map<ShaderType, String> expected = transformed(key, marker);
        AtomicInteger calls = new AtomicInteger();
        assertEquals(expected, cache(root, fingerprint).getOrTransform(key, () -> {
            calls.incrementAndGet();
            return expected;
        }));
        assertEquals(1, calls.get(), "Distinct semantic keys must execute the transformation");
        assertHit(root, fingerprint, key, expected);
    }

    private static void assertHit(Path root, String fingerprint, ShaderTransformer.TransformKey<?> key,
                                  Map<ShaderType, String> expected) {
        assertEquals(expected, cache(root, fingerprint).getOrTransform(key, () -> {
            throw new AssertionError("Expected persisted transformed GLSL");
        }));
    }

    private static Map<ShaderType, String> transformed(ShaderTransformer.TransformKey<?> key, int marker) {
        Map<ShaderType, String> result = new LinkedHashMap<>();
        for (ShaderType stage : key.inputs().keySet()) {
            result.put(stage, source(marker + stage.ordinal()));
        }
        return result;
    }

    private static String source(int marker) {
        return "#version 330 core\nvoid main() { float transformed = " + marker + ".0; }\n";
    }

    private static ShaderTransformer.TransformKey<Parameters> key(Patch patch, Map<ShaderType, String> sources,
                                                                  Parameters parameters) {
        return new ShaderTransformer.TransformKey<>(patch, sources, parameters);
    }

    private static ShaderTransformer.TransformKey<Parameters> textureKey(Map<ShaderType, String> sources,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> mappings) {
        return key(Patch.VANILLA, sources, vanilla(Patch.VANILLA, mappings, AlphaTest.ALWAYS,
                false, false, inputs(-1), false, false));
    }

    private static VanillaParameters vanilla() {
        return vanilla(Patch.VANILLA, textures(), AlphaTest.ALWAYS, false, false, inputs(-1), false, false);
    }

    private static VanillaParameters vanilla(Patch patch,
            Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> mappings,
            AlphaTest alpha, boolean lines, boolean chunkOffset, ShaderAttributeInputs attributes,
            boolean geometry, boolean tessellation) {
        return new VanillaParameters(patch, mappings, alpha, lines, chunkOffset, attributes, geometry, tessellation);
    }

    private static Object2ObjectMap<Tri<String, TextureType, TextureStage>, String> textures() {
        return new Object2ObjectLinkedOpenHashMap<>();
    }

    private static ShaderAttributeInputs inputs(int enabled) {
        return new ShaderAttributeInputs(enabled == 0, enabled == 1, enabled == 2, enabled == 3,
                enabled == 4, enabled == 5, enabled == 6, enabled == 7);
    }

    private static List<Path> entries(Path directory) throws IOException {
        try (var files = Files.walk(directory)) {
            return files.filter(path -> path.getFileName().toString().endsWith(".dat")).sorted().toList();
        }
    }

    private static byte[] compressed(String json) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var output = new DeflaterOutputStream(bytes)) {
            output.write(json.getBytes(StandardCharsets.UTF_8));
        }
        return bytes.toByteArray();
    }

    private record TestVertexType(Map<String, String> defines) implements ChunkVertexType {
        @Override
        public float getPositionScale() {
            return 1.0f;
        }

        @Override
        public float getPositionOffset() {
            return 0.0f;
        }

        @Override
        public float getTextureScale() {
            return 1.0f;
        }

        @Override
        public GlVertexFormat getVertexFormat() {
            throw new AssertionError("Disk keys must not depend on GL vertex format internals");
        }

        @Override
        public ChunkVertexEncoder createEncoder() {
            throw new AssertionError("Disk caching must not construct vertex encoders");
        }

        @Override
        public Map<String, String> getDefines() {
            return defines;
        }
    }

    private static final class DerivedVanillaParameters extends VanillaParameters {
        private DerivedVanillaParameters() {
            super(Patch.VANILLA, textures(), AlphaTest.ALWAYS, false, false, inputs(-1), false, false);
        }
    }
}
