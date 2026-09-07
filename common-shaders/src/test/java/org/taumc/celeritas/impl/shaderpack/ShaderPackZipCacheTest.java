// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaderpack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class ShaderPackZipCacheTest {
    @TempDir
    Path directory;

    private final List<FileSystem> openedSystems = new ArrayList<>();

    private ShaderPackZipCache cache(int capacity) {
        return new ShaderPackZipCache(capacity, path -> {
            FileSystem system = FileSystems.newFileSystem(path, getClass().getClassLoader());
            this.openedSystems.add(system);
            return system;
        });
    }

    private Path zip(String filename, String entry, String content) throws IOException {
        Path archive = this.directory.resolve(filename);
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(archive))) {
            ZipEntry zipEntry = new ZipEntry(entry);
            zipEntry.setTime(0);
            output.putNextEntry(zipEntry);
            output.write(content.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return archive;
    }

    @Test
    void validationIsCachedWithoutKeepingAnArchiveOpen() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("pack.zip", "shaders/main.fsh", "first");

        assertTrue(cache.isValid(archive));
        assertFalse(this.openedSystems.get(0).isOpen());
        assertTrue(cache.isValid(archive));
        assertEquals(1, this.openedSystems.size());

        try (var opened = cache.open(archive).orElseThrow()) {
            assertEquals(2, this.openedSystems.size());
            assertEquals("first", Files.readString(opened.shaderDirectory().resolve("main.fsh")));
            assertTrue(opened.fileSystem().isOpen());
        }
        assertTrue(this.openedSystems.stream().noneMatch(FileSystem::isOpen));
    }

    @Test
    void firstLoadOpensOnceAndFindsImplicitNestedDirectories() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("nested.zip", "pack-master/shaders/main.fsh", "shader");

        try (var opened = cache.open(archive).orElseThrow()) {
            assertEquals("/pack-master/shaders", opened.shaderDirectory().toString());
            assertEquals("shader", Files.readString(opened.shaderDirectory().resolve("main.fsh")));
            assertEquals(1, this.openedSystems.size());
        }
        assertTrue(cache.isValid(archive));
        assertEquals(1, this.openedSystems.size());
    }

    @Test
    void modificationTimeInvalidatesValidation() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("pack.zip", "shaders/main.fsh", "first");
        assertTrue(cache.isValid(archive));
        FileTime original = Files.getLastModifiedTime(archive);
        Files.setLastModifiedTime(archive, FileTime.fromMillis(original.toMillis() + 2000));

        assertTrue(cache.isValid(archive));
        assertEquals(2, this.openedSystems.size());
    }

    @Test
    void changedSizeInvalidatesEvenWhenTimestampIsPreserved() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("pack.zip", "shaders/main.fsh", "first");
        assertTrue(cache.isValid(archive));
        FileTime original = Files.getLastModifiedTime(archive);
        zip("pack.zip", "removed/main.fsh", "different shader contents");
        Files.setLastModifiedTime(archive, original);

        assertFalse(cache.isValid(archive));
        assertTrue(this.openedSystems.stream().noneMatch(FileSystem::isOpen));
    }

    @Test
    void replacementIdentityInvalidatesSameSizeAndTimestamp() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("pack.zip", "shaders/main.fsh", "first");
        assertTrue(cache.isValid(archive));
        BasicFileAttributes original = Files.readAttributes(archive, BasicFileAttributes.class);
        Path replacement = zip("replacement.zip", "removed/main.fsh", "first");
        assertEquals(original.size(), Files.size(replacement));
        Files.setLastModifiedTime(replacement, original.lastModifiedTime());
        Object replacementKey = Files.readAttributes(replacement, BasicFileAttributes.class).fileKey();
        assumeTrue(original.fileKey() != null && replacementKey != null
                && !original.fileKey().equals(replacementKey));
        Files.move(replacement, archive, StandardCopyOption.REPLACE_EXISTING);

        assertFalse(cache.isValid(archive));
    }

    @Test
    void actualLoadsAlwaysReadFreshContentDespiteMatchingMetadata() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("pack.zip", "shaders/main.fsh", "first");
        assertTrue(cache.isValid(archive));
        FileTime original = Files.getLastModifiedTime(archive);
        zip("pack.zip", "shaders/main.fsh", "other");
        Files.setLastModifiedTime(archive, original);

        try (var opened = cache.open(archive).orElseThrow()) {
            assertEquals("other", Files.readString(opened.shaderDirectory().resolve("main.fsh")));
        }
    }

    @Test
    void actualLoadRechecksCachedDirectoryDespiteMatchingMetadata() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("pack.zip", "shaders/main.fsh", "first");
        assertTrue(cache.isValid(archive));
        FileTime original = Files.getLastModifiedTime(archive);
        zip("pack.zip", "removed/main.fsh", "first");
        Files.setLastModifiedTime(archive, original);

        assertTrue(cache.open(archive).isEmpty());
        assertTrue(this.openedSystems.stream().noneMatch(FileSystem::isOpen));
    }

    @Test
    void deletionAndCorruptionDoNotRemainVerified() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("pack.zip", "shaders/main.fsh", "first");
        assertTrue(cache.isValid(archive));
        Files.delete(archive);
        assertThrows(IOException.class, () -> cache.isValid(archive));
        Files.writeString(archive, "invalid zip");
        assertThrows(IOException.class, () -> cache.isValid(archive));
        zip("pack.zip", "removed/main.fsh", "first");
        assertFalse(cache.isValid(archive));
        zip("pack.zip", "shaders/main.fsh", "first");
        assertTrue(cache.isValid(archive));
    }

    @Test
    void regularFileNamedShadersIsNotAccepted() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path archive = zip("pack.zip", "shaders", "not a directory");
        assertFalse(cache.isValid(archive));
        assertTrue(this.openedSystems.stream().noneMatch(FileSystem::isOpen));
    }

    @Test
    void cacheIsBoundedAndCanBeCleared() throws IOException {
        ShaderPackZipCache cache = cache(2);
        Path first = zip("first.zip", "shaders/main.fsh", "first");
        Path second = zip("second.zip", "shaders/main.fsh", "second");
        Path third = zip("third.zip", "shaders/main.fsh", "third");
        assertTrue(cache.isValid(first));
        assertTrue(cache.isValid(second));
        assertTrue(cache.isValid(first));
        assertTrue(cache.isValid(third));
        assertTrue(cache.isValid(first));
        assertEquals(3, this.openedSystems.size());
        assertTrue(cache.isValid(second));
        assertEquals(4, this.openedSystems.size());
        cache.clear();
        assertTrue(cache.isValid(second));
        assertEquals(5, this.openedSystems.size());
    }
}
