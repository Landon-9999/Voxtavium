// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaderpack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ShaderPackBlacklistTest {
    @TempDir
    Path root;

    private Path zip(String filename, String entry, String source) throws IOException {
        Path path = root.resolve(filename);
        try (var output = new ZipOutputStream(Files.newOutputStream(path))) {
            output.putNextEntry(new ZipEntry(entry));
            output.write(source.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return path;
    }

    @Test
    void blocksKnownPackNamesAndAllowsUnrelatedPacks() throws IOException {
        assertTrue(ShaderPackBlacklist.getPackBlockReason(zip("Noble v1.9.6.zip",
                "shaders/programs/post/anti_aliasing.glsl", "void main() {}\n")).isPresent());
        assertTrue(ShaderPackBlacklist.getPackBlockReason(zip("other.zip",
                "shaders/final.fsh", "void main() {}\n")).isEmpty());
        Files.createDirectories(root.resolve("folder/shaders"));
        assertTrue(ShaderPackBlacklist.getPackBlockReason(root.resolve("folder")).isEmpty());
    }

    @Test
    void rejectsUnreadableArchiveInsteadOfReportingItCompatible() throws IOException {
        Path bad = root.resolve("bad.zip");
        Files.writeString(bad, "invalid zip");
        assertThrows(IOException.class, () -> ShaderPackBlacklist.getPackBlockReason(bad));
    }

    @Test
    void blocksPackIdentityInRenamedNestedAndExtractedPacks() throws IOException {
        String pack = System.getenv("NOBLE_TEST_PACK");
        assumeTrue(pack != null, "Set NOBLE_TEST_PACK to validate against the external Noble v1.9.6 ZIP");
        String source;
        try (var archive = new ZipFile(pack)) {
            try (var input = archive.getInputStream(archive.getEntry("shaders/shaders.properties"))) {
                source = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        String entry = "shaders/shaders.properties";
        var expected = ShaderPackBlacklist.getPackBlockReason(Path.of(pack));
        assertEquals("celeritas.shaders.blocked_noble", expected.orElseThrow());
        assertEquals(expected, ShaderPackBlacklist.getPackBlockReason(zip("renamed.zip", entry, source)));
        assertEquals(expected, ShaderPackBlacklist.getPackBlockReason(zip("nested.zip", "outer/" + entry,
                source.replace("\r\n", "\n"))));
        Path folder = root.resolve("extracted");
        Files.createDirectories(folder.resolve(entry).getParent());
        Files.writeString(folder.resolve(entry), source);
        assertEquals(expected, ShaderPackBlacklist.getPackBlockReason(folder));
        assertEquals(expected, ShaderPackBlacklist.getShaderDirectoryBlockReason(folder.resolve("shaders")));
        Files.writeString(folder.resolve(entry), source + "\n#define CHANGED_SOURCE 1\n");
        assertEquals(expected, ShaderPackBlacklist.getPackBlockReason(folder));
    }

    @Test
    void detectsIdentityWithoutTaaAndDoesNotMatchCredits() throws IOException {
        assertTrue(ShaderPackBlacklist.getPackBlockReason(zip("future.zip", "shaders/shaders.properties",
                "# Noble Shaders #\nversion=99\n")).isPresent());
        assertTrue(ShaderPackBlacklist.getPackBlockReason(zip("fork.zip", "shaders/settings.glsl",
                "/* Noble Shaders */\n#define REWRITTEN_TAA 1\n")).isPresent());
        assertTrue(ShaderPackBlacklist.getPackBlockReason(zip("credits.zip", "shaders/shaders.properties",
                "# Thanks to Noble Shaders for inspiration\n")).isEmpty());
    }

    @Test
    void blocksNewerUpstreamPack() throws IOException {
        String pack = System.getenv("NOBLE_UPSTREAM_TEST_PACK");
        assumeTrue(pack != null, "Set NOBLE_UPSTREAM_TEST_PACK to validate the external upstream ZIP");
        assertEquals("celeritas.shaders.blocked_noble",
                ShaderPackBlacklist.getPackBlockReason(Path.of(pack)).orElseThrow());
    }

    @Test
    void recognizesEveryRequestedFamilyAndSupportsConfigBypass() throws IOException {
        var names = Map.ofEntries(
                Map.entry("Noble v1.7.zip", "noble"),
                Map.entry("MakeUp-UltraFast-9.5e.zip", "makeup"),
                Map.entry("Shrimple_v0.12.zip", "shrimple"),
                Map.entry("Just Colored Lighting (1.0.1).zip", "just_colored_lighting"),
                Map.entry("Arc_v0.15.2.zip", "arc"),
                Map.entry("Aurora's Shaders.zip", "aurora"),
                Map.entry("Ebin-Resurrected-v1.5.6.zip", "ebin"),
                Map.entry("Glimmer-v1.5.2.zip", "glimmer"),
                Map.entry("Insanity-Shader-Universal-v1.650.zip", "insanity"),
                Map.entry("Pegasus (v0.3.9a).zip", "pegasus"),
                Map.entry("Pixel-Perfect-1-5-2a.zip", "pixel_perfect"),
                Map.entry("RedHat_v34.3.1.zip", "redhat"),
                Map.entry("RenderPearl v2.8.0-beta.4.zip", "renderpearl"),
                Map.entry("ReShaded [v.1.4.2] 26.1.zip", "reshaded"),
                Map.entry("Reverie Beta v0.9.zip", "reverie_beta"),
                Map.entry("SoftVoxelsLite_v2.0.zip", "softvoxelslite"),
                Map.entry("Stereo's_Default+_v2.4.zip", "stereos_default"),
                Map.entry("Visual-Vibrance-v0.3.5a.zip", "visual_vibrance"),
                Map.entry("Voyager shader 2.0.8.zip", "voyager"));
        for (var entry : names.entrySet()) {
            String reason = "celeritas.shaders.blocked_" + entry.getValue();
            assertEquals(reason, ShaderPackBlacklist.getPackNameBlockReason(entry.getKey(), false).orElseThrow());
            assertEquals(reason, ShaderPackBlacklist.getPackNameBlockReason("./" + entry.getKey(), false).orElseThrow());
            assertTrue(ShaderPackBlacklist.getPackNameBlockReason(entry.getKey(), true).isEmpty());
            Path pack = zip(entry.getKey(), "shaders/shaders.properties", "clouds=off\n");
            assertEquals(reason, ShaderPackBlacklist.getPackBlockReason(pack).orElseThrow());
            assertTrue(ShaderPackBlacklist.getPackBlockReason(pack, true).isEmpty());
        }
        Path source = root.resolve("identity/shaders/shaders.properties");
        Files.createDirectories(source.getParent());
        Files.writeString(source, "# Noble Shaders #\n");
        assertTrue(ShaderPackBlacklist.getShaderDirectoryBlockReason(source.getParent(), true).isEmpty());
        assertTrue(ShaderPackBlacklist.getPackBlockReason(source.getParent().getParent(), true).isEmpty());
    }

    @Test
    void detectsNestedPackNamesButNotSimilarNames() throws IOException {
        assertEquals("celeritas.shaders.blocked_shrimple", ShaderPackBlacklist.getPackBlockReason(
                zip("renamed-shrimple.zip", "Shrimple-main/shaders/shaders.properties", "clouds=off\n")).orElseThrow());
        for (String name : new String[]{"Arctic.zip", "Arcane.zip", "Reverie v1.0.zip", "SoftVoxels.zip", "BSL_v10.zip"}) {
            assertTrue(ShaderPackBlacklist.getPackNameBlockReason(name, false).isEmpty(), name);
        }
    }
}
