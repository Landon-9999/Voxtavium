// SPDX-License-Identifier: LGPL-3.0-or-later

package net.irisshaders.iris.gl.blending;

import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;

public final class VintageAlphaTestStorage {
    private static boolean locked;
    private static boolean deferredEnabled;
    private static int deferredFunction;
    private static float deferredReference;

    private VintageAlphaTestStorage() {
    }

    public static boolean isLocked() {
        return locked;
    }

    public static void overrideOff() {
        if (!locked) {
            deferredEnabled = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
            deferredFunction = GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC);
            deferredReference = GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF);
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
