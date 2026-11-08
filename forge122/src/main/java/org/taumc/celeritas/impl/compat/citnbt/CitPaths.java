package org.taumc.celeritas.impl.compat.citnbt;

import java.util.ArrayDeque;
import java.util.Deque;

public final class CitPaths {
    private CitPaths() {
    }

    public static String resolve(String sourceId, String value, boolean model) {
        return resolve(sourceId, value, model, false);
    }

    public static String resolveResource(String sourceId, String value) {
        return resolve(sourceId, value, false, true);
    }

    private static String resolve(String sourceId, String value, boolean model, boolean resource) {
        int sourceColon = sourceId.indexOf(':');
        String namespace = sourceColon < 0 ? "minecraft" : sourceId.substring(0, sourceColon);
        String sourcePath = sourceColon < 0 ? sourceId : sourceId.substring(sourceColon + 1);
        String path = value.trim();
        if (path.isEmpty()) throw new IllegalArgumentException("Empty " + (model ? "model" : "texture") + " path in " + sourceId);
        int colon = path.indexOf(':');
        boolean absolute = colon >= 0;
        if (absolute) {
            namespace = path.substring(0, colon);
            path = path.substring(colon + 1);
        }
        if (path.startsWith("assets/")) {
            int slash = path.indexOf('/', 7);
            if (slash < 0) throw new IllegalArgumentException("Invalid asset path '" + value + "' in " + sourceId);
            namespace = path.substring(7, slash);
            path = path.substring(slash + 1);
            absolute = true;
        }
        String suffix = model ? ".json" : ".png";
        if (!resource && path.endsWith(suffix)) path = path.substring(0, path.length() - suffix.length());
        if (path.startsWith("~/")) {
            path = (sourcePath.startsWith("mcpatcher/") ? "mcpatcher/" : "optifine/") + path.substring(2);
        } else if (path.startsWith("/")) {
            path = path.substring(1);
        } else if (!absolute && (path.startsWith("./") || path.startsWith("../") || path.indexOf('/') < 0)) {
            int slash = sourcePath.lastIndexOf('/');
            path = (slash < 0 ? "" : sourcePath.substring(0, slash + 1)) + path;
        }
        path = normalize(path, sourceId);
        String root = model ? "models/" : "textures/";
        if (!resource && path.startsWith(root)) path = path.substring(root.length());
        if (!namespace.matches("[a-z0-9_.-]+") || namespace.equals(".") || namespace.equals("..") || !isSafePath(path)) {
            throw new IllegalArgumentException("Invalid asset path '" + value + "' in " + sourceId);
        }
        return namespace + ':' + path + (resource && !path.endsWith(".png") ? ".png" : "");
    }

    static boolean isSafePath(String path) {
        if (path.isEmpty()) return false;
        for (int index = 0; index < path.length(); index++) {
            char character = path.charAt(index);
            if (character == '\\' || character == ':' || Character.isISOControl(character)) return false;
        }
        return true;
    }

    private static String normalize(String path, String sourceId) {
        Deque<String> parts = new ArrayDeque<>();
        for (String part : path.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) {
                if (parts.isEmpty()) throw new IllegalArgumentException("Asset path escapes namespace root in " + sourceId + ": " + path);
                parts.removeLast();
            } else {
                parts.addLast(part);
            }
        }
        return String.join("/", parts);
    }
}
