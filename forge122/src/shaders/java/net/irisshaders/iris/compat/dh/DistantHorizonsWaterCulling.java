package net.irisshaders.iris.compat.dh;

import com.seibel.distanthorizons.api.enums.rendering.EDhApiBlockMaterial;
import net.irisshaders.iris.pipeline.foss_transform.DHTerrainTransformer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import static com.mitchej123.glsm.GLStateManagerService.GL_STATE_MANAGER;

final class DistantHorizonsWaterCulling {
    interface Camera {
        boolean inWater(float partialTicks);
    }

    private final Camera camera;
    private boolean pending;
    private int guardedProgram;
    private int waterMaterial;

    DistantHorizonsWaterCulling(Camera camera) {
        this.camera = camera;
    }

    void begin(float partialTicks) {
        pending = camera.inWater(partialTicks);
    }

    void beforeBuffer() {
        if (!pending) return;
        pending = false;
        if (!GL11.glIsEnabled(GL11.GL_CULL_FACE)) return;
        int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        if (program == 0) return;
        int location = GL20.glGetUniformLocation(program, DHTerrainTransformer.WATER_MATERIAL_UNIFORM);
        if (location == -1) return;

        GL20.glUniform1i(location, EDhApiBlockMaterial.WATER.index);
        guardedProgram = program;
        waterMaterial = location;
        GL_STATE_MANAGER.disableCullFace();
    }

    void restore() {
        pending = false;
        if (guardedProgram == 0) return;
        GL_STATE_MANAGER.enableCullFace();
        int current = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        if (current != guardedProgram) GL20.glUseProgram(guardedProgram);
        GL20.glUniform1i(waterMaterial, 0);
        if (current != guardedProgram) GL20.glUseProgram(current);
        guardedProgram = 0;
    }
}
