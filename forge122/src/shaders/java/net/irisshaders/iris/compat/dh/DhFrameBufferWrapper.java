package net.irisshaders.iris.compat.dh;

// SPDX-License-Identifier: LGPL-3.0-or-later

import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiFramebuffer;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import org.lwjgl.opengl.GL32;

public final class DhFrameBufferWrapper implements IDhApiFramebuffer {
    private final GlFramebuffer framebuffer;

    public DhFrameBufferWrapper(GlFramebuffer framebuffer) {
        this.framebuffer = framebuffer;
    }

    @Override
    public boolean overrideThisFrame() {
        return true;
    }

    @Override
    public void bind() {
        framebuffer.bind();
    }

    @Override
    public void addDepthAttachment(int texture, boolean combinedStencil) {
    }

    @Override
    public int getId() {
        return framebuffer.getId();
    }

    @Override
    public int getStatus() {
        bind();
        return GL32.glCheckFramebufferStatus(GL32.GL_FRAMEBUFFER);
    }

    @Override
    public void addColorAttachment(int index, int texture) {
    }

    @Override
    public void destroy() {
    }
}
