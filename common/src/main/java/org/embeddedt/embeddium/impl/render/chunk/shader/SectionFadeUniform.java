package org.embeddedt.embeddium.impl.render.chunk.shader;

import org.embeddedt.embeddium.impl.gl.shader.ShaderBindingContext;
import org.embeddedt.embeddium.impl.gl.shader.uniform.GlUniformFloatArray;
import org.embeddedt.embeddium.impl.render.chunk.region.RenderRegion;

import static org.taumc.celeritas.lwjgl.LWJGLServiceProvider.LWJGL;

public final class SectionFadeUniform extends GlUniformFloatArray {
    private boolean complete;

    private SectionFadeUniform(int location) {
        super(location);
    }

    public static SectionFadeUniform bind(ShaderBindingContext context) {
        return context.bindUniformIfPresent("celeritas_SectionFade", SectionFadeUniform::new);
    }

    public void upload(RenderRegion region, long now, long durationNanos) {
        long newest = region.getNewestSectionLoadTime();
        boolean finished = newest == 0 || now - newest >= durationNanos;
        if (finished && this.complete) return;

        try (var stack = LWJGL.stackPush()) {
            var progress = stack.mallocFloat(RenderRegion.REGION_SIZE);
            if (finished) {
                for (int i = 0; i < RenderRegion.REGION_SIZE; i++) progress.put(i, 1.0f);
            } else {
                float scale = 1.0f / durationNanos;
                long[] starts = region.getSectionLoadTimes();
                for (int i = 0; i < starts.length; i++) {
                    progress.put(i, starts[i] == 0 ? 1.0f : Math.min(1.0f, Math.max(0L, now - starts[i]) * scale));
                }
            }
            set(progress);
        }
        this.complete = finished;
    }
}
