// SPDX-License-Identifier: LGPL-3.0-or-later

package org.taumc.celeritas.impl.compat.shouldersurfing;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.fml.common.Loader;
import org.taumc.celeritas.CeleritasVintage;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

public final class ShoulderSurfingCompat {
    private static Method currentPerspective;
    private static Method nextPerspective;
    private static Method getInstance;
    private static Method changePerspective;
    private static Method rememberLastPerspective;
    private static Method setDefaultPerspective;
    private static Field clientConfig;
    private static boolean initialized;
    private static boolean available;
    private static boolean warned;
    private static int handledPerspectiveCycles;
    private static boolean crosshairMatrixPushed;

    private ShoulderSurfingCompat() {
    }

    public static boolean cyclePerspective() {
        if (!Loader.isModLoaded("shouldersurfing")) {
            return false;
        }

        boolean changed = false;
        try {
            initialize();
            if (!available) {
                return false;
            }

            Object current = currentPerspective.invoke(null);
            Object next = nextPerspective.invoke(current);
            changePerspective.invoke(getInstance.invoke(null), next);
            changed = true;

            Object config = clientConfig.get(null);
            if (config != null && (boolean)rememberLastPerspective.invoke(config)) {
                setDefaultPerspective.invoke(config, next);
            }

            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnUnavailable(exception);
            return changed;
        }
    }

    public static Object capturePerspective() {
        if (!Loader.isModLoaded("shouldersurfing")) {
            return null;
        }

        try {
            initialize();
            return available ? currentPerspective.invoke(null) : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warnUnavailable(exception);
            return null;
        }
    }

    public static void recordHandledPerspectiveCycle() {
        handledPerspectiveCycles++;
    }

    public static boolean consumeHandledPerspectiveCycle() {
        if (handledPerspectiveCycles == 0) {
            return false;
        }

        handledPerspectiveCycles--;
        return true;
    }

    public static void clearHandledPerspectiveCycles() {
        handledPerspectiveCycles = 0;
    }

    public static void pushCrosshairMatrix() {
        if (!CeleritasVintage.options().advanced.useCpuCameraMatrices) {
            crosshairMatrixPushed = false;
            GlStateManager.pushMatrix();
            return;
        }

        if (crosshairMatrixPushed) {
            GlStateManager.popMatrix();
        }

        GlStateManager.pushMatrix();
        crosshairMatrixPushed = true;
    }

    public static boolean popCrosshairMatrix() {
        if (!CeleritasVintage.options().advanced.useCpuCameraMatrices) {
            crosshairMatrixPushed = false;
            return false;
        }

        if (crosshairMatrixPushed) {
            GlStateManager.popMatrix();
            crosshairMatrixPushed = false;
        }

        return true;
    }

    private static void initialize() throws ReflectiveOperationException {
        if (initialized) {
            return;
        }

        initialized = true;
        ClassLoader loader = ShoulderSurfingCompat.class.getClassLoader();
        Class<?> perspective = Class.forName(
                "com.teamderpy.shouldersurfing.config.Perspective", false, loader);
        Class<?> shoulderInstance = Class.forName(
                "com.teamderpy.shouldersurfing.client.ShoulderInstance", false, loader);
        Class<?> config = Class.forName(
                "com.teamderpy.shouldersurfing.config.Config", false, loader);
        Class<?> clientConfigClass = Class.forName(
                "com.teamderpy.shouldersurfing.config.Config$ClientConfig", false, loader);

        currentPerspective = perspective.getMethod("current");
        nextPerspective = perspective.getMethod("next");
        getInstance = shoulderInstance.getMethod("getInstance");
        changePerspective = shoulderInstance.getMethod("changePerspective", perspective);
        rememberLastPerspective = clientConfigClass.getMethod("doRememberLastPerspective");
        setDefaultPerspective = clientConfigClass.getMethod("setDefaultPerspective", perspective);
        clientConfig = config.getField("CLIENT");
        available = true;
    }

    private static void warnUnavailable(Throwable exception) {
        if (!warned) {
            warned = true;
            CeleritasVintage.logger().warn(
                    "Falling back to vanilla perspective cycling: Shoulder Surfing compatibility is unavailable ({})",
                    exception.toString());
        }
    }
}
