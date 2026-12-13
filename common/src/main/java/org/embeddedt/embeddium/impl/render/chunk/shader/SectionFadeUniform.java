package org.embeddedt.embeddium.impl.render.chunk.shader;

import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloatArray;
import org.embeddedt.embeddium.impl.render.chunk.LocalSectionIndex;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;
import org.embeddedt.embeddium.impl.render.viewport.CameraTransform;
import org.embeddedt.embeddium.impl.util.PositionUtil;
import org.jetbrains.annotations.Nullable;

import java.nio.FloatBuffer;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class SectionFadeUniform extends GlUniformFloatArray {
    private static final int STRIDE = RenderRegion.REGION_LENGTH + 2;
    private static final int PACKED_SIZE = (RenderRegion.REGION_WIDTH + 2) * STRIDE * 2;
    private boolean complete;

    private SectionFadeUniform(int location) {
        super(location);
    }

    public static SectionFadeUniform bind(ShaderBindingContext context) {
        return context.bindUniformIfPresent("celeritas_SectionFade", SectionFadeUniform::new);
    }

    public void upload(RenderRegion region, long now, long durationNanos, CameraTransform camera) {
        long newest = region.getNewestSectionLoadTime();
        boolean finished = newest == 0 || now - newest >= durationNanos;
        if (finished && this.complete) return;

        try (var stack = LWJGL.stackPush()) {
            if (finished) {
                set(stack.mallocFloat(1).put(0, -1.0f));
            } else {
                var progress = stack.mallocFloat(PACKED_SIZE);
                fill(progress, region, now, durationNanos, PositionUtil.posToSectionCoord(camera.x),
                        PositionUtil.posToSectionCoord(camera.z));
                set(progress);
            }
        }
        this.complete = finished;
    }

    private static void fill(FloatBuffer progress, RenderRegion region, long now, long duration, int cameraX, int cameraZ) {
        for (int dx = -1; dx <= 1; dx++) {
            int minX = dx < 0 ? -1 : dx * RenderRegion.REGION_WIDTH;
            int endX = minX + (dx == 0 ? RenderRegion.REGION_WIDTH : 1);
            for (int dz = -1; dz <= 1; dz++) {
                int minZ = dz < 0 ? -1 : dz * RenderRegion.REGION_LENGTH;
                int endZ = minZ + (dz == 0 ? RenderRegion.REGION_LENGTH : 1);
                var below = region.getRelativeRegion(dx, -1, dz);
                var middle = region.getRelativeRegion(dx, 0, dz);
                var above = region.getRelativeRegion(dx, 1, dz);
                for (int x = minX; x < endX; x++) {
                    for (int z = minZ; z < endZ; z++) {
                        int index = LocalSectionIndex.pack(x, 0, z);
                        int offset = ((x + 1) * STRIDE + z + 1) * 2;
                        progress.put(offset, sample(below, index + 3, now, duration, cameraX, cameraZ)
                                | sample(middle, index, now, duration, cameraX, cameraZ) << 8
                                | sample(middle, index + 1, now, duration, cameraX, cameraZ) << 16);
                        progress.put(offset + 1, sample(middle, index + 2, now, duration, cameraX, cameraZ)
                                | sample(middle, index + 3, now, duration, cameraX, cameraZ) << 8
                                | sample(above, index, now, duration, cameraX, cameraZ) << 16);
                    }
                }
            }
        }
    }

    private static int sample(@Nullable RenderRegion region, int index, long now, long duration, int cameraX, int cameraZ) {
        if (region == null) return 0;
        var section = region.getSection(index);
        return section == null ? 0 : Math.round(section.getFadeProgress(now, duration, cameraX, cameraZ) * 255.0f);
    }
}
