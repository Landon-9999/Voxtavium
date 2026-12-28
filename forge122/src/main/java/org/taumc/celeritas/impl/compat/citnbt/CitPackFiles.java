package org.taumc.celeritas.impl.compat.citnbt;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

public final class CitPackFiles {
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");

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
                    String domain = namespace.getFileName().toString();
                    if (!NAMESPACE.matcher(domain).matches()) continue;
                    String textures = domain.equals("minecraft") ? "textures/entity" : "textures";
                    for (String directory : new String[]{"optifine", "mcpatcher", "etf/random/entity", "random/entity", textures}) {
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

    private static boolean entityFile(String path) {
        if (path.startsWith("optifine/random/entity/") || path.startsWith("optifine/mob/")
                || path.startsWith("mcpatcher/mob/") || path.startsWith("etf/random/entity/")
                || path.startsWith("random/entity/")) {
            return path.endsWith(".png") || path.endsWith(".properties");
        }
        if (!path.startsWith("textures/") || path.startsWith("textures/blocks/") || path.startsWith("textures/items/")) return false;
        return path.endsWith(".properties") || path.endsWith("_blink.png")
                || path.endsWith(".png") && Character.isDigit(path.charAt(path.length() - 5));
    }

    private static boolean valid(String name) {
        int slash = name.indexOf('/');
        if (slash <= 0 || name.startsWith("./") || name.startsWith("../")) return false;
        String path = name.substring(slash + 1);
        if (!path.startsWith("optifine/") && !path.startsWith("mcpatcher/")) {
            if (name.startsWith("minecraft/textures/") && !path.startsWith("textures/entity/")) return false;
            if (!entityFile(path)) return false;
        }
        return NAMESPACE.matcher(name).region(0, slash).matches()
                && CitPaths.isSafePath(path) && path.equals(path.toLowerCase(Locale.ROOT)) && !path.contains("//")
                && !path.startsWith("../") && !path.contains("/../") && !path.contains("/./");
    }
}
