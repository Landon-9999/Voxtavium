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
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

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
    void allowsDelistedPacksWithoutBypass() throws IOException {
        for (String name : new String[]{"Aurora's Shaders", "Insanity-Shader-Universal-v1.650", "Noble v1.9.9",
                "Glimmer-v1.5.2", "MakeUp-UltraFast-9.6a", "Pixel-Perfect-1-5-2a", "RedHat_v34.3.1",
                "RenderPearl v2.7.2", "Reverie Beta v0.9", "Stereo's_Default+_v2.4"}) {
            Path pack = zip(name + ".zip", name + "/shaders/shaders.properties", "clouds=off\n");
            assertTrue(ShaderPackBlacklist.getPackBlockReason(pack).isEmpty(), name);
            Path shaders = Files.createDirectories(root.resolve(name).resolve("shaders"));
            assertTrue(ShaderPackBlacklist.getShaderDirectoryBlockReason(shaders).isEmpty(), name);
        }
    }

    @Test
    void rejectsUnreadableArchiveInsteadOfReportingItCompatible() throws IOException {
        Path bad = root.resolve("bad.zip");
        Files.writeString(bad, "invalid zip");
        assertThrows(IOException.class, () -> ShaderPackBlacklist.getPackBlockReason(bad));
    }

    @Test
    void allowsRenamedAndExtractedNoblePacks() throws IOException {
        String header = "# Noble Shaders #\n";
        assertTrue(ShaderPackBlacklist.getPackBlockReason(zip("renamed.zip", "shaders/shaders.properties", header)).isEmpty());
        assertTrue(ShaderPackBlacklist.getPackBlockReason(zip("nested.zip", "outer/shaders/settings.glsl",
                "/* Noble Shaders */\n")).isEmpty());
        Path shaders = Files.createDirectories(root.resolve("extracted/shaders"));
        Files.writeString(shaders.resolve("shaders.properties"), header);
        assertTrue(ShaderPackBlacklist.getPackBlockReason(shaders.getParent()).isEmpty());
        assertTrue(ShaderPackBlacklist.getShaderDirectoryBlockReason(shaders).isEmpty());
    }

    @Test
    void blocksRemainingFamiliesAndSupportsConfigBypass() throws IOException {
        var names = Map.ofEntries(
                Map.entry("Shrimple_v0.12.zip", "shrimple"),
                Map.entry("Just Colored Lighting (1.0.1).zip", "just_colored_lighting"),
                Map.entry("Arc_v0.15.2.zip", "arc"),
                Map.entry("Ebin-Resurrected-v1.5.6.zip", "ebin"),
                Map.entry("I Like Vanilla v1.5.0 (Optifine, Vanilla Style).zip", "i_like_vanilla"),
                Map.entry("iLikeVanilla.zip", "i_like_vanilla"),
                Map.entry("Pegasus (v0.3.9a).zip", "pegasus"),
                Map.entry("ReShaded [v.1.4.2] 26.1.zip", "reshaded"),
                Map.entry("Skygleam Shaders V3.1.zip", "skygleam"),
                Map.entry("SoftVoxelsLite_v2.0.zip", "softvoxelslite"),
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
        Path shaders = Files.createDirectories(root.resolve("Shrimple-main/shaders"));
        assertEquals("celeritas.shaders.blocked_shrimple",
                ShaderPackBlacklist.getShaderDirectoryBlockReason(shaders).orElseThrow());
        assertTrue(ShaderPackBlacklist.getShaderDirectoryBlockReason(shaders, true).isEmpty());
        assertTrue(ShaderPackBlacklist.getPackBlockReason(shaders.getParent(), true).isEmpty());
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
