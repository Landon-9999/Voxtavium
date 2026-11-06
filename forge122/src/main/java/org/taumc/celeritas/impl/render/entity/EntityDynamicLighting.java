package org.taumc.celeritas.impl.render.entity;

import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import org.taumc.celeritas.impl.render.light.DynamicLighting;

public final class EntityDynamicLighting {
    private static int blockLight;

    private EntityDynamicLighting() {
    }

    public static int getCombinedLight(Entity entity, float partialTicks, int packedLight) {
        double x = interpolate(entity.lastTickPosX, entity.posX, entity.ticksExisted, partialTicks);
        double y = interpolate(entity.lastTickPosY, entity.posY, entity.ticksExisted, partialTicks);
        double z = interpolate(entity.lastTickPosZ, entity.posZ, entity.ticksExisted, partialTicks);
        return DynamicLighting.getCombinedLight(entity.world, x, y + receiverHeight(entity), z, packedLight);
    }

    public static int begin(Entity entity, float partialTicks) {
        int previous = blockLight;
        blockLight = getCombinedLight(entity, partialTicks, 0) & 0xFFFF;
        return previous;
    }

    public static int begin(Entity entity, double x, double y, double z) {
        int previous = blockLight;
        blockLight = DynamicLighting.getCombinedLight(entity.world, x, y + receiverHeight(entity), z, 0) & 0xFFFF;
        return previous;
    }

    public static void end(int previous) {
        blockLight = previous;
    }

    public static boolean isActive() {
        return blockLight > 0;
    }

    public static float mergeBlockLight(int textureUnit, float original) {
        return blockLight > 0 && textureUnit == OpenGlHelper.lightmapTexUnit && blockLight > original
                ? blockLight : original;
    }

    public static void applyLightmap() {
        if (blockLight > 0 && blockLight > OpenGlHelper.lastBrightnessX) {
            OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit,
                    blockLight, OpenGlHelper.lastBrightnessY);
        }
    }

    private static double receiverHeight(Entity entity) {
        return entity instanceof EntityLivingBase ? entity.getEyeHeight() : entity.height * 0.5;
    }

    private static double interpolate(double previous, double current, int ticksExisted, float partialTicks) {
        return ticksExisted == 0 ? current : previous + (current - previous) * partialTicks;
    }
}
