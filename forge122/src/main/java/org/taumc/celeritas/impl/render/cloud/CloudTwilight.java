package org.taumc.celeritas.impl.render.cloud;

import net.minecraft.client.Minecraft;
import net.minecraft.util.math.Vec3d;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;

public final class CloudTwilight {
    private static final float UNDERSIDE_WEIGHT = 0.4F;
    private static final float AMBIENT_SHARE = 0.4F;

    private CloudTwilight() {
    }

    public static Vec3d ambient(Vec3d base, float partialTicks) {
        return tint(base, partialTicks, UNDERSIDE_WEIGHT * AMBIENT_SHARE);
    }

    static Vec3d underside(Vec3d base, float partialTicks) {
        return tint(base, partialTicks, UNDERSIDE_WEIGHT);
    }

    static Vec3d ambient(Vec3d base, Vec3d underside) {
        if (base == underside) return base;
        return new Vec3d(base.x + (underside.x - base.x) * AMBIENT_SHARE,
                base.y + (underside.y - base.y) * AMBIENT_SHARE, base.z + (underside.z - base.z) * AMBIENT_SHARE);
    }

    private static Vec3d tint(Vec3d base, float partialTicks, float weight) {
        if (!CeleritasVintage.options().quality.useSmoothSky || CeleritasShadersApi.getInstance().isShaderPackInUse()) return base;
        var world = Minecraft.getMinecraft().world;
        float[] twilight = world.provider.calcSunriseSunsetColors(world.getCelestialAngle(partialTicks), partialTicks);
        if (twilight == null) return base;
        weight *= twilight[3] * (1.0F - world.getRainStrength(partialTicks));
        if (weight <= 0.0F) return base;
        return new Vec3d(base.x * (1.0 + weight * (twilight[0] - 1.0)),
                base.y * (1.0 + weight * (twilight[1] - 1.0)), base.z * (1.0 + weight * (twilight[2] - 1.0)));
    }
}
