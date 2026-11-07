package org.taumc.celeritas.impl.shaderpack;

import net.irisshaders.iris.helpers.StringPair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ShaderPackFingerprintTest {
    private static final FileTime ORIGINAL_TIME = FileTime.fromMillis(1_600_000_000_000L);
    private static final FileTime CHANGED_TIME = FileTime.fromMillis(1_600_000_010_000L);

    @TempDir
    Path directory;

    @Test
    void zipSizeAndModificationTimeIndependentlyInvalidateSnapshot() throws IOException {
        Path archive = directory.resolve("pack.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new ZipEntry("shaders/main.fsh"));
            output.write(new byte[]{1, 2, 3});
            output.closeEntry();
        }
        Files.setLastModifiedTime(archive, ORIGINAL_TIME);
        List<String> original = ShaderPackFingerprint.stampPackFiles(archive, null);
        assertNotNull(original);
        assertEquals(original, ShaderPackFingerprint.stampPackFiles(archive, null));

        Files.setLastModifiedTime(archive, CHANGED_TIME);
        assertNotEquals(original, ShaderPackFingerprint.stampPackFiles(archive, null));

        byte[] contents = Files.readAllBytes(archive);
        Files.write(archive, java.util.Arrays.copyOf(contents, contents.length + 1));
        Files.setLastModifiedTime(archive, ORIGINAL_TIME);
        assertNotEquals(original, ShaderPackFingerprint.stampPackFiles(archive, null));
        assertThrows(UnsupportedOperationException.class, () -> original.add("changed"));
    }

    @Test
    void nestedDirectoryFileChangesInvalidateSnapshot() throws IOException {
        Path shaders = Files.createDirectories(directory.resolve("pack/shaders"));
        Path pack = shaders.getParent();
        Path main = writeShader(shaders.resolve("main.fsh"), "first");
        Path nested = writeShader(shaders.resolve("world0/lib/common.glsl"), "nested");
        List<String> original = ShaderPackFingerprint.stampPackFiles(pack, shaders);
        assertNotNull(original);
        assertEquals(2, original.size());

        Path added = writeShader(shaders.resolve("world0/lib/added.glsl"), "added");
        assertNotEquals(original, ShaderPackFingerprint.stampPackFiles(pack, shaders));
        Files.delete(added);
        assertEquals(original, ShaderPackFingerprint.stampPackFiles(pack, shaders));

        Path renamed = nested.resolveSibling("renamed.glsl");
        Files.move(nested, renamed);
        assertNotEquals(original, ShaderPackFingerprint.stampPackFiles(pack, shaders));
        Files.move(renamed, nested);
        assertEquals(original, ShaderPackFingerprint.stampPackFiles(pack, shaders));

        Files.setLastModifiedTime(nested, CHANGED_TIME);
        assertNotEquals(original, ShaderPackFingerprint.stampPackFiles(pack, shaders));
        Files.setLastModifiedTime(nested, ORIGINAL_TIME);
        Files.writeString(main, "longer contents");
        Files.setLastModifiedTime(main, ORIGINAL_TIME);
        assertNotEquals(original, ShaderPackFingerprint.stampPackFiles(pack, shaders));
        writeShader(main, "first");
        assertEquals(original, ShaderPackFingerprint.stampPackFiles(pack, shaders));

        Files.delete(nested);
        assertNotEquals(original, ShaderPackFingerprint.stampPackFiles(pack, shaders));
        assertEquals(2, original.size());
        assertThrows(UnsupportedOperationException.class, () -> original.clear());
    }

    @Test
    void directorySnapshotUsesRelativeNamesAndNotEnumerationOrder() throws IOException {
        Path first = Files.createDirectories(directory.resolve("first/shaders"));
        Path second = Files.createDirectories(directory.resolve("second/shaders"));
        writeShader(first.resolve("z.fsh"), "z");
        writeShader(first.resolve("nested/a.glsl"), "a");
        writeShader(second.resolve("nested/a.glsl"), "a");
        writeShader(second.resolve("z.fsh"), "z");

        List<String> original = ShaderPackFingerprint.stampPackFiles(first.getParent(), first);
        assertNotNull(original);
        assertEquals(original, ShaderPackFingerprint.stampPackFiles(second.getParent(), second));
        Files.createDirectories(first.resolve("empty/nested"));
        writeShader(first.getParent().resolve("outside.txt"), "outside");
        assertEquals(original, ShaderPackFingerprint.stampPackFiles(first.getParent(), first));
    }

    @Test
    void equalityIncludesNameOptionsEnvironmentAndFiles() {
        Map<String, String> options = Map.of("quality", "high", "shadows", "on");
        List<StringPair> defines = List.of(new StringPair("MC_VERSION", "11202"), new StringPair("IRIS", "1"));
        ShaderPackFingerprint original = new ShaderPackFingerprint("pack", options, defines, List.of("stamp"));
        Map<String, String> reorderedOptions = new java.util.LinkedHashMap<>();
        reorderedOptions.put("shadows", "on");
        reorderedOptions.put("quality", "high");
        assertEquals(original, new ShaderPackFingerprint("pack", reorderedOptions,
                List.of(new StringPair("MC_VERSION", "11202"), new StringPair("IRIS", "1")), List.of("stamp")));
        assertNotEquals(original, new ShaderPackFingerprint("other", options, defines, List.of("stamp")));
        assertNotEquals(original, new ShaderPackFingerprint("pack", Map.of("quality", "low", "shadows", "on"), defines, List.of("stamp")));
        assertNotEquals(original, new ShaderPackFingerprint("pack", Map.of("quality", "high"), defines, List.of("stamp")));
        assertNotEquals(original, new ShaderPackFingerprint("pack", options,
                List.of(new StringPair("MC_VERSION", "11203"), new StringPair("IRIS", "1")), List.of("stamp")));
        assertNotEquals(original, new ShaderPackFingerprint("pack", options, List.of(defines.get(1), defines.get(0)), List.of("stamp")));
        assertNotEquals(original, new ShaderPackFingerprint("pack", options, List.of(defines.get(0)), List.of("stamp")));
        assertNotEquals(original, new ShaderPackFingerprint("pack", options, defines, List.of("different")));
    }

    @Test
    void constructorFreezesAllMutableInputs() {
        Map<String, String> options = new HashMap<>(Map.of("quality", "high"));
        List<StringPair> defines = new ArrayList<>(List.of(new StringPair("IRIS", "1")));
        List<String> stamps = new ArrayList<>(List.of("stamp"));
        ShaderPackFingerprint fingerprint = new ShaderPackFingerprint("pack", options, defines, stamps);
        ShaderPackFingerprint expected = new ShaderPackFingerprint("pack", Map.copyOf(options), List.copyOf(defines), List.copyOf(stamps));

        options.put("quality", "low");
        defines.clear();
        stamps.add("another");
        assertEquals(expected, fingerprint);
        assertThrows(UnsupportedOperationException.class, () -> fingerprint.options().put("quality", "low"));
        assertThrows(UnsupportedOperationException.class, () -> fingerprint.environmentDefines().clear());
        assertThrows(UnsupportedOperationException.class, () -> fingerprint.fileStamps().add("another"));
    }

    @Test
    void unavailableSourcesReturnNullRatherThanEmptySnapshot() throws IOException {
        Path missing = directory.resolve("missing");
        assertNull(ShaderPackFingerprint.stampPackFiles(missing, missing.resolve("shaders")));
        Path pack = Files.createDirectories(directory.resolve("pack"));
        assertNull(ShaderPackFingerprint.stampPackFiles(pack, pack.resolve("shaders")));
        Path notDirectory = Files.writeString(pack.resolve("shaders"), "not a directory");
        assertNull(ShaderPackFingerprint.stampPackFiles(pack, notDirectory));
        Files.delete(notDirectory);
        Path shaders = Files.createDirectory(pack.resolve("shaders"));
        assertEquals(List.of(), ShaderPackFingerprint.stampPackFiles(pack, shaders));
        Files.delete(shaders);
        assertNull(ShaderPackFingerprint.stampPackFiles(pack, shaders));
    }

    private Path writeShader(Path path, String content) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
        Files.setLastModifiedTime(path, ORIGINAL_TIME);
        return path;
    }
}
