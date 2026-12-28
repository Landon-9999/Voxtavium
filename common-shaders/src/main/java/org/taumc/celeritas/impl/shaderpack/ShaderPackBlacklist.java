// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.shaderpack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

public final class ShaderPackBlacklist {
    private static final List<NamedEntry> PACKS = List.of(
            named("shrimple", "shrimple"),
            named("just[-_\\s]*colored[-_\\s]*lighting", "just_colored_lighting"),
            named("arc", "arc"),
            named("ebin", "ebin"),
            named("i[-_\\s]*like[-_\\s]*vanilla", "i_like_vanilla"),
            named("pegasus", "pegasus"),
            named("re[-_\\s]*shaded", "reshaded"),
            named("sky[-_\\s]*gleam", "skygleam"),
            named("soft[-_\\s]*voxels[-_\\s]*lite", "softvoxelslite"),
            named("visual[-_\\s]*vibrance", "visual_vibrance"),
            named("voyager", "voyager"));

    private ShaderPackBlacklist() {
    }

    private static NamedEntry named(String pattern, String key) {
        return new NamedEntry(Pattern.compile("(?i)^" + pattern + "(?=$|[^a-z]|v[0-9])"),
                "celeritas.shaders.blocked_" + key);
    }

    public static Optional<String> getPackNameBlockReason(String name, boolean bypass) {
        if (bypass) {
            return Optional.empty();
        }
        String path = name.replace('\\', '/');
        String normalized = path.substring(path.lastIndexOf('/') + 1).replaceAll("§.", "").strip();
        for (NamedEntry entry : PACKS) {
            if (entry.name().matcher(normalized).find()) {
                return Optional.of(entry.reason());
            }
        }
        return Optional.empty();
    }

    public static Optional<String> getShaderDirectoryBlockReason(Path shaders) {
        return getShaderDirectoryBlockReason(shaders, false);
    }

    public static Optional<String> getShaderDirectoryBlockReason(Path shaders, boolean bypass) {
        Path parent = shaders.getParent();
        if (parent == null || parent.getFileName() == null) return Optional.empty();
        return getPackNameBlockReason(parent.getFileName().toString(), bypass);
    }

    public static Optional<String> getPackBlockReason(Path pack) throws IOException {
        return getPackBlockReason(pack, false);
    }

    public static Optional<String> getPackBlockReason(Path pack, boolean bypass) throws IOException {
        if (bypass) {
            return Optional.empty();
        }
        Optional<String> named = getPackNameBlockReason(pack.getFileName().toString(), false);
        if (named.isPresent() || Files.isDirectory(pack)) {
            return named;
        }
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            var files = zip.entries();
            while (files.hasMoreElements()) {
                String path = files.nextElement().getName();
                int shaders = path.indexOf("/shaders/");
                if (shaders <= 0 || path.startsWith("shaders/")) continue;
                for (String component : path.substring(0, shaders).split("/")) {
                    Optional<String> nestedName = getPackNameBlockReason(component, false);
                    if (nestedName.isPresent()) return nestedName;
                }
            }
        }
        return Optional.empty();
    }

    private record NamedEntry(Pattern name, String reason) {
    }
}
