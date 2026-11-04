package org.taumc.celeritas.impl.compat.citnbt;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;

public final class CitPackFiles {
    private CitPackFiles() {
    }

    public static Set<String> scan(File file, boolean flattened) throws IOException {
        if (file == null) return Set.of();
        Set<String> result = new TreeSet<>();
        if (file.isDirectory()) {
            Path root = flattened ? file.toPath() : file.toPath().resolve("assets");
            if (!Files.isDirectory(root)) return result;
            try (var namespaces = Files.list(root)) {
                for (Path namespace : namespaces.filter(Files::isDirectory).toList()) {
                    for (String directory : new String[]{"optifine", "mcpatcher"}) {
                        Path base = namespace.resolve(directory);
                        if (!Files.isDirectory(base)) continue;
                        try (var files = Files.walk(base)) {
                            files.filter(Files::isRegularFile).forEach(path -> {
                                String name = root.relativize(path).toString().replace(File.separatorChar, '/');
                                if (valid(name)) result.add(name);
                            });
                        }
                    }
                }
            } catch (UncheckedIOException exception) {
                throw exception.getCause();
            }
        } else if (file.isFile()) {
            try (ZipFile zip = new ZipFile(file)) {
                var entries = zip.entries();
                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    String name = entry.getName();
                    if (!entry.isDirectory() && name.startsWith("assets/")) {
                        name = name.substring(7);
                        if (valid(name)) result.add(name);
                    }
                }
            }
        }
        return result;
    }

    private static boolean valid(String name) {
        int slash = name.indexOf('/');
        if (slash <= 0 || !name.substring(0, slash).matches("[a-z0-9_.-]+")) return false;
        String path = name.substring(slash + 1);
        return (path.startsWith("optifine/") || path.startsWith("mcpatcher/"))
                && CitPaths.isSafePath(path) && path.equals(path.toLowerCase(Locale.ROOT)) && !path.contains("//")
                && !path.startsWith("../") && !path.contains("/../") && !path.contains("/./");
    }
}
