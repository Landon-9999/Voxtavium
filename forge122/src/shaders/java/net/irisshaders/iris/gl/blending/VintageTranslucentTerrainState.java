// SPDX-License-Identifier: LGPL-3.0-only
package net.irisshaders.iris.gl.blending;

import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;

public final class VintageTranslucentTerrainState {
    private boolean active;
    private boolean previousDepthMask;
    private boolean ownsAlphaLock;

    public void begin() {
        if (active) return;
        previousDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        ownsAlphaLock = !VintageAlphaTestStorage.isLocked();
        if (ownsAlphaLock) VintageAlphaTestStorage.overrideOff();
        GlStateManager.depthMask(true);
        active = true;
    }

    public void end() {
        if (!active) return;
        active = false;
        try {
            GlStateManager.depthMask(previousDepthMask);
        } finally {
            if (ownsAlphaLock) VintageAlphaTestStorage.restore();
            ownsAlphaLock = false;
        }
    }
}
