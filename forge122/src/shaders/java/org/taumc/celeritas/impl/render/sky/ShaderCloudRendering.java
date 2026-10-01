package org.taumc.celeritas.impl.render.sky;

// SPDX-License-Identifier: LGPL-3.0-or-later

import net.irisshaders.iris.pipeline.VintageIrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.shaderpack.properties.CloudSetting;

import java.util.function.BooleanSupplier;

public final class ShaderCloudRendering {
    private static BooleanSupplier distantHorizonsCloudPresence = () -> false;

    private ShaderCloudRendering() {
    }

    public static void setDistantHorizonsCloudPresence(BooleanSupplier cloudPresence) {
        distantHorizonsCloudPresence = cloudPresence;
    }

    public static boolean shouldSuppressVanilla(WorldRenderingPipeline pipeline) {
        return pipeline != null && pipeline.getCloudSetting() == CloudSetting.OFF
                || (!(pipeline instanceof VintageIrisRenderingPipeline)
                    || !shouldSuppressDistantHorizons((VintageIrisRenderingPipeline) pipeline))
                    && distantHorizonsCloudPresence.getAsBoolean();
    }

    public static boolean shouldSuppressDistantHorizons(VintageIrisRenderingPipeline pipeline) {
        CloudSetting setting = pipeline.getDHCloudSetting();
        return setting == CloudSetting.OFF
                || setting == CloudSetting.DEFAULT && pipeline.getCloudSetting() == CloudSetting.OFF;
    }
}
