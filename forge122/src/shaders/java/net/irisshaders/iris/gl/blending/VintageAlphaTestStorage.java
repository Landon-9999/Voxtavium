// SPDX-License-Identifier: LGPL-3.0-or-later

package net.irisshaders.iris.gl.blending;

import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;

public final class VintageAlphaTestStorage {
    private static boolean locked;
    private static boolean deferredEnabled;
    private static int deferredFunction;
    private static float deferredReference;
    private static boolean trackedStateInitialized;
    private static boolean trackedEnabled;
    private static int trackedFunction = GL11.GL_ALWAYS;
    private static float trackedReference = -1.0F;

    private VintageAlphaTestStorage() {
    }

    public static boolean isLocked() {
        return locked;
    }

    public static void overrideOff() {
        overrideOff(false);
    }

    public static void overrideOff(boolean useTrackedState) {
        if (!locked) {
            if (useTrackedState && trackedStateInitialized) {
                deferredEnabled = trackedEnabled;
                deferredFunction = trackedFunction;
                deferredReference = trackedReference;
            } else {
                deferredEnabled = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
                deferredFunction = GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC);
                deferredReference = GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF);
                trackedEnabled = deferredEnabled;
                trackedFunction = deferredFunction;
                trackedReference = deferredReference;
                trackedStateInitialized = true;
            }
        }

        locked = false;
        GlStateManager.disableAlpha();
        locked = true;
    }

    public static void deferToggle(boolean enabled) {
        deferredEnabled = enabled;
    }

    public static void deferFunction(int function, float reference) {
        deferredFunction = function;
        deferredReference = reference;
    }

    public static void trackToggle(boolean enabled) {
        trackedEnabled = enabled;
    }

    public static void trackFunction(int function, float reference) {
        trackedFunction = function;
        trackedReference = reference;
    }

    public static void restore() {
        if (!locked) {
            return;
        }

        locked = false;
        if (deferredEnabled) {
            GlStateManager.enableAlpha();
        } else {
            GlStateManager.disableAlpha();
        }
        GlStateManager.alphaFunc(deferredFunction, deferredReference);
    }
}
