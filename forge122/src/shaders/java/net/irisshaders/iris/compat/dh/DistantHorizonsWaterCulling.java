package net.irisshaders.iris.compat.dh;

import com.seibel.distanthorizons.api.enums.rendering.EDhApiRenderPass;
import org.lwjgl.opengl.GL11;

import static com.mitchej123.glsm.GLStateManagerService.GL_STATE_MANAGER;

final class DistantHorizonsWaterCulling {
    interface Camera {
        boolean inWater(float partialTicks);
    }

    private final Camera camera;
    private boolean pending;
    private boolean disabledCull;

    DistantHorizonsWaterCulling(Camera camera) {
        this.camera = camera;
    }

    void begin(EDhApiRenderPass pass, boolean blending, boolean shadow, float partialTicks) {
        restore();
        boolean transparent = pass == EDhApiRenderPass.TRANSPARENT
                || pass == EDhApiRenderPass.OPAQUE_AND_TRANSPARENT && blending;
        pending = transparent && !shadow && camera.inWater(partialTicks);
    }

    void beforeBuffer() {
        if (!pending) return;
        pending = false;
        if (GL11.glIsEnabled(GL11.GL_CULL_FACE)) {
            GL_STATE_MANAGER.disableCullFace();
            disabledCull = true;
        }
    }

    void restore() {
        pending = false;
        if (disabledCull) {
            GL_STATE_MANAGER.enableCullFace();
            disabledCull = false;
        }
    }
}
