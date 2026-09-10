// SPDX-License-Identifier: LGPL-3.0-only
package org.taumc.celeritas.impl.render.model;

import org.lwjgl.opengl.GL11;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class DisplayListState {
    private static final MethodHandle TRACKED_QUERY = findTrackedQuery();

    private DisplayListState() {
    }

    private static MethodHandle findTrackedQuery() {
        try {
            return MethodHandles.publicLookup().findStatic(GL11.class, "celeritas$isCompilingDisplayList",
                    MethodType.methodType(boolean.class));
        } catch (NoSuchMethodException | IllegalAccessException exception) {
            return null;
        }
    }

    public static boolean isCompiling() {
        if (TRACKED_QUERY == null) return GL11.glGetInteger(GL11.GL_LIST_INDEX) != 0;
        try {
            return (boolean) TRACKED_QUERY.invokeExact();
        } catch (RuntimeException | Error exception) {
            throw exception;
        } catch (Throwable exception) {
            throw new IllegalStateException("Unable to read display-list state", exception);
        }
    }
}
