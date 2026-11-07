package org.taumc.celeritas.impl.shaderpack;

import net.irisshaders.iris.helpers.StringPair;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public record ShaderPackFingerprint(String name, Map<String, String> options,
                                    List<StringPair> environmentDefines, List<String> fileStamps) {
    public ShaderPackFingerprint {
        options = Map.copyOf(options);
        environmentDefines = List.copyOf(environmentDefines);
        fileStamps = List.copyOf(fileStamps);
    }

    public static List<String> stampPackFiles(Path packRoot, Path shadersPath) {
        try {
            BasicFileAttributes rootAttributes = Files.readAttributes(packRoot, BasicFileAttributes.class);
            if (rootAttributes.isRegularFile()) {
                return List.of(rootAttributes.size() + ":" + rootAttributes.lastModifiedTime());
            }
            if (!rootAttributes.isDirectory()
                    || !Files.readAttributes(shadersPath, BasicFileAttributes.class).isDirectory()) {
                return null;
            }
            List<String> stamps = new ArrayList<>();
            try (Stream<Path> paths = Files.walk(shadersPath)) {
                var iterator = paths.iterator();
                while (iterator.hasNext()) {
                    Path path = iterator.next();
                    BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
                    if (attributes.isRegularFile()) {
                        stamps.add(shadersPath.relativize(path) + "\0" + attributes.size()
                                + "\0" + attributes.lastModifiedTime());
                    }
                }
            }
            stamps.sort(String::compareTo);
            return List.copyOf(stamps);
        } catch (IOException | UncheckedIOException | SecurityException e) {
            return null;
        }
    }
}
