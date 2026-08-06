package org.taumc.celeritas.impl.render.sky;

// SPDX-License-Identifier: LGPL-3.0-or-later

import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.properties.CloudSetting;
import org.taumc.celeritas.CeleritasVintage;

public final class ShaderCloudRendering {
    private ShaderCloudRendering() {
    }

    public static boolean shouldSuppressVanilla(WorldRenderingPipeline pipeline) {
        CloudSetting setting = pipeline.getCloudSetting();
        return setting == CloudSetting.OFF
                || setting == CloudSetting.DEFAULT && automaticDetectionEnabled() && pipeline.hasShaderClouds();
    }

    public static boolean shouldSuppressDistantHorizons(VintageIrisRenderingPipeline pipeline) {
        CloudSetting setting = pipeline.getDHCloudSetting();
        return setting == CloudSetting.OFF
                || setting == CloudSetting.DEFAULT && shouldSuppressVanilla(pipeline);
    }

    private static boolean automaticDetectionEnabled() {
        return CeleritasVintage.options().quality.detectShaderClouds;
    }
}
