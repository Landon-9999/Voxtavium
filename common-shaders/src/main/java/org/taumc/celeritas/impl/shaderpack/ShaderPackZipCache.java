// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaderpack;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.stream.Stream;

public final class ShaderPackZipCache {
    private final int capacity;
    private final ZipOpener opener;
    private final LinkedHashMap<Path, VerifiedPack> entries = new LinkedHashMap<>(16, 0.75f, true);

    public ShaderPackZipCache() {
        this(256, path -> FileSystems.newFileSystem(path, ShaderPackZipCache.class.getClassLoader()));
    }

    ShaderPackZipCache(int capacity, ZipOpener opener) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Cache capacity must be positive");
        }
        this.capacity = capacity;
        this.opener = opener;
    }

    public synchronized boolean isValid(Path archive) throws IOException {
        Path key = archive.toAbsolutePath().normalize();
        Fingerprint fingerprint = this.readFingerprint(key);
        VerifiedPack cached = this.entries.get(key);
        if (cached != null && cached.fingerprint().equals(fingerprint)) {
            return true;
        }

        Optional<OpenedPack> opened = this.open(key);
        if (opened.isEmpty()) {
            return false;
        }
        try (OpenedPack pack = opened.get()) {
            return true;
        }
    }

    public synchronized Optional<OpenedPack> open(Path archive) throws IOException {
        Path key = archive.toAbsolutePath().normalize();
        Fingerprint fingerprint = this.readFingerprint(key);
        VerifiedPack cached = this.entries.remove(key);
        FileSystem fileSystem = this.opener.open(key);
        boolean retained = false;
        try {
            Path directory = null;
            if (cached != null && cached.fingerprint().equals(fingerprint)) {
                Path candidate = fileSystem.getPath(cached.directory());
                if (Files.isDirectory(candidate)) {
                    directory = candidate;
                }
            }
            if (directory == null) {
                directory = findShaderDirectory(fileSystem.getRootDirectories().iterator().next()).orElse(null);
            }
            if (directory == null) {
                return Optional.empty();
            }

            Fingerprint current = this.readFingerprint(key);
            if (!fingerprint.equals(current)) {
                throw new IOException("Shader pack changed while opening: " + archive);
            }
            this.entries.put(key, new VerifiedPack(current, directory.toString()));
            if (this.entries.size() > this.capacity) {
                this.entries.remove(this.entries.keySet().iterator().next());
            }

            OpenedPack pack = new OpenedPack(fileSystem, directory);
            retained = true;
            return Optional.of(pack);
        } finally {
            if (!retained) {
                fileSystem.close();
            }
        }
    }

    public synchronized void clear() {
        this.entries.clear();
    }

    private Fingerprint readFingerprint(Path archive) throws IOException {
        try {
            BasicFileAttributes attributes = Files.readAttributes(archive, BasicFileAttributes.class);
            if (!attributes.isRegularFile()) {
                throw new IOException("Shader pack is not a regular file: " + archive);
            }
            return new Fingerprint(attributes.size(), attributes.lastModifiedTime(),
                    attributes.creationTime(), attributes.fileKey());
        } catch (IOException e) {
            this.entries.remove(archive);
            throw e;
        }
    }

    public static Optional<Path> findShaderDirectory(Path root) throws IOException {
        Path direct = root.resolve("shaders");
        if (Files.isDirectory(direct)) {
            return Optional.of(direct);
        }
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.filter(path -> !path.equals(root) && path.endsWith("shaders"))
                    .filter(path -> !isResourcePackShaderDirectory(path))
                    .filter(Files::isDirectory)
                    .findFirst();
        }
    }

    private static boolean isResourcePackShaderDirectory(Path directory) {
        Path namespace = directory.getParent();
        Path assets = namespace == null ? null : namespace.getParent();
        return assets != null && assets.endsWith("assets");
    }

    public record OpenedPack(FileSystem fileSystem, Path shaderDirectory) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            this.fileSystem.close();
        }
    }

    private record Fingerprint(long size, FileTime modified, FileTime created, Object fileKey) {}

    private record VerifiedPack(Fingerprint fingerprint, String directory) {}

    @FunctionalInterface
    interface ZipOpener {
        FileSystem open(Path archive) throws IOException;
    }
}
