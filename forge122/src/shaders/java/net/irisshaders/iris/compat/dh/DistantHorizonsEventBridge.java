package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

public final class DistantHorizonsEventBridge {
    private static final String EVENTS_CLASS = "net.irisshaders.iris.compat.dh.LodRendererEvents";
    private static boolean unavailable;
    private static Method configureForWorldRender;
    private static Method reloadIfPending;
    private static Method setCameraOffset;

    private DistantHorizonsEventBridge() {
    }

    public static void configureForWorldRender(boolean shaderPackActive) {
        if (resolve()) {
            invoke(configureForWorldRender, shaderPackActive);
        }
    }

    public static void reloadIfPending() {
        if (resolve()) {
            invoke(reloadIfPending);
        }
    }

    public static void setCameraOffset(float x, float y, float z) {
        if (resolve()) {
            invoke(setCameraOffset, x, y, z);
        }
    }

    private static synchronized boolean resolve() {
        if (unavailable) {
            return false;
        }

        if (configureForWorldRender != null) {
            return true;
        }

        try {
            Class<?> events = Class.forName(EVENTS_CLASS, false, DistantHorizonsEventBridge.class.getClassLoader());
            configureForWorldRender = events.getMethod("configureForWorldRender", boolean.class);
            reloadIfPending = events.getMethod("reloadIfPending");
            setCameraOffset = events.getMethod("setCameraOffset", float.class, float.class, float.class);
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            unavailable = true;
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            unavailable = true;
            return false;
        }
    }

    private static void invoke(Method method, Object... arguments) {
        try {
            method.invoke(null, arguments);
        } catch (IllegalAccessException | InvocationTargetException | LinkageError | RuntimeException e) {
            unavailable = true;
        }
    }
}
