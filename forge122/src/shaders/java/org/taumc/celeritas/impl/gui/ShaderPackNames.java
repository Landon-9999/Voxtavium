package org.taumc.celeritas.impl.gui;

import java.util.regex.Pattern;

final class ShaderPackNames {
    private static final Pattern VERSIONED_NAME = Pattern.compile(
            "^(.+?)[ _-]+([rv]?\\d+(?:\\.\\d+)+(?:[._-][A-Za-z0-9]+)*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD_BOUNDARY = Pattern.compile("(?<=[a-z])(?=[A-Z])");

    private ShaderPackNames() {
    }

    static String displayName(String filename) {
        String name = filename.length() > 4 && filename.regionMatches(true, filename.length() - 4, ".zip", 0, 4)
                ? filename.substring(0, filename.length() - 4) : filename;
        var version = VERSIONED_NAME.matcher(name);
        if (!version.matches()) return name;
        String title = WORD_BOUNDARY.matcher(version.group(1).replace('_', ' ')).replaceAll(" ");
        return title + " - " + version.group(2);
    }
}
