package org.taumc.celeritas.impl.compat.jed;

import net.minecraftforge.client.IRenderHandler;
import org.taumc.celeritas.CeleritasVintage;

public record JedSkySettings(IRenderHandler renderer, boolean endSky, boolean disableSun, boolean disableMoon,
                             boolean disableStars) {
    public static final JedSkySettings NONE = new JedSkySettings(null, false, false, false, false);

    public static JedSkySettings read(IRenderHandler renderer) {
        if (renderer == null) return NONE;
        Class<?> type = renderer.getClass();
        if (type.getName().equals("fi.dy.masa.justenoughdimensions.client.render.SkyRenderer")) {
            try {
                var renderType = type.getDeclaredField("skyRenderType");
                renderType.setAccessible(true);
                if (renderType.getInt(renderer) == 2) {
                    return new JedSkySettings(renderer, true, true, true, true);
                }
                var field = type.getDeclaredField("skySettings");
                field.setAccessible(true);
                Object settings = field.get(renderer);
                Class<?> settingsType = field.getType();
                return new JedSkySettings(renderer, false,
                        settingsType.getField("disableSun").getBoolean(settings),
                        settingsType.getField("disableMoon").getBoolean(settings),
                        settingsType.getField("disableStars").getBoolean(settings));
            } catch (ReflectiveOperationException e) {
                CeleritasVintage.logger().warn("Unable to read Just Enough Dimensions sky settings", e);
            }
        }
        return new JedSkySettings(renderer, false, false, false, false);
    }
}
