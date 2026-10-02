package org.taumc.celeritas.impl.shaders;

import net.irisshaders.iris.gl.blending.BlendModeStorage;
import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.minecraft.client.renderer.OpenGlHelper;
import org.jetbrains.annotations.Nullable;

public final class EntityLayerShaderState {
    private static VintageIrisRenderingPipeline activePipeline;

    private EntityLayerShaderState() {
    }

    @Nullable
    public static VintageIrisRenderingPipeline getActivePipeline() {
        return activePipeline;
    }

    public static void setActivePipeline(@Nullable VintageIrisRenderingPipeline pipeline) {
        activePipeline = pipeline;
    }

    public static void blendChanged() {
        VintageIrisRenderingPipeline pipeline = activePipeline;
        if (pipeline != null && !BlendModeStorage.isApplyingOverride()) {
            pipeline.updateVintageEntityLayerBlend();
        }
    }

    public static void lightmapChanged(int unit, float x, float y) {
        VintageIrisRenderingPipeline pipeline = activePipeline;
        if (pipeline != null && unit == OpenGlHelper.lightmapTexUnit) {
            pipeline.updateVintageEntityLayerLightmap(x, y);
        }
    }
}
