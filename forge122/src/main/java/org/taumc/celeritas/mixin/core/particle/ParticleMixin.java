/*
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package org.taumc.celeritas.mixin.core.particle;

import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.render.light.DynamicLighting;
import org.taumc.celeritas.impl.render.particle.DynamicLightParticle;
import org.taumc.celeritas.impl.render.particle.ParticleLightCache;

@Mixin(Particle.class)
public abstract class ParticleMixin implements DynamicLightParticle {
    @Unique private static final int[] celeritas$particleQuad = new int[28];

    @Shadow protected int particleTextureIndexX;
    @Shadow protected int particleTextureIndexY;
    @Shadow protected float particleScale;
    @Shadow protected TextureAtlasSprite particleTexture;
    @Shadow protected double prevPosX;
    @Shadow protected double prevPosY;
    @Shadow protected double prevPosZ;
    @Shadow protected double posX;
    @Shadow protected double posY;
    @Shadow protected double posZ;
    @Shadow protected float particleRed;
    @Shadow protected float particleGreen;
    @Shadow protected float particleBlue;
    @Shadow protected float particleAlpha;
    @Shadow protected float particleAngle;
    @Shadow protected float prevParticleAngle;
    @Shadow protected World world;
    @Shadow protected boolean onGround;
    @Shadow public abstract AxisAlignedBB getBoundingBox();
    @Shadow public abstract void setBoundingBox(AxisAlignedBB box);
    @Shadow protected abstract void resetPositionToBB();

    @Inject(method = "move", at = @At(value = "INVOKE_ASSIGN",
            target = "Lnet/minecraft/world/World;getCollisionBoxes(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/AxisAlignedBB;)Ljava/util/List;"),
            cancellable = true)
    private void celeritas$moveThroughEmptySpace(double x, double y, double z, CallbackInfo ci,
                                                 @Local List<AxisAlignedBB> collisions) {
        if (collisions.isEmpty()) {
            this.setBoundingBox(this.getBoundingBox().offset(x, y, z));
            this.resetPositionToBB();
            this.onGround = false;
            ci.cancel();
        }
    }

    /**
     * @author embeddedt
     * @reason Reuse block light lookups within each particle render pass
     */
    @Overwrite
    public int getBrightnessForRender(float partialTick) {
        return ParticleLightCache.getBrightness(this.world, this.posX, this.posY, this.posZ);
    }

    @Override
    public int celeritas$getDynamicLight(float partialTicks) {
        return DynamicLighting.getCombinedLight(this.world,
                this.prevPosX + (this.posX - this.prevPosX) * partialTicks,
                this.prevPosY + (this.posY - this.prevPosY) * partialTicks,
                this.prevPosZ + (this.posZ - this.prevPosZ) * partialTicks, 0);
    }

    /**
     * @author JellySquid
     * @reason Avoid temporary vectors and arrays while building ordinary particle billboards
     */
    @Overwrite
    public void renderParticle(BufferBuilder buffer, Entity entity, float partialTicks,
                               float rotationX, float rotationXZ, float rotationZ,
                               float rotationYZ, float rotationXY) {
        if (!CeleritasVintage.options().advanced.useFastParticleRendering) {
            this.celeritas$renderParticleVanilla(buffer, partialTicks, rotationX, rotationXZ,
                    rotationZ, rotationYZ, rotationXY);
            return;
        }

        float minU = (float) this.particleTextureIndexX / 16.0F;
        float maxU = minU + 0.0624375F;
        float minV = (float) this.particleTextureIndexY / 16.0F;
        float maxV = minV + 0.0624375F;
        float scale = 0.1F * this.particleScale;

        if (this.particleTexture != null) {
            minU = this.particleTexture.getMinU();
            maxU = this.particleTexture.getMaxU();
            minV = this.particleTexture.getMinV();
            maxV = this.particleTexture.getMaxV();
        }

        float x = (float) (this.prevPosX + (this.posX - this.prevPosX) * partialTicks - Particle.interpPosX);
        float y = (float) (this.prevPosY + (this.posY - this.prevPosY) * partialTicks - Particle.interpPosY);
        float z = (float) (this.prevPosZ + (this.posZ - this.prevPosZ) * partialTicks - Particle.interpPosZ);
        int brightness = this.getBrightnessForRender(partialTicks);
        int lightX = brightness >> 16 & 65535;
        int lightY = brightness & 65535;

        float x0 = -rotationX * scale - rotationYZ * scale;
        float y0 = -rotationXZ * scale;
        float z0 = -rotationZ * scale - rotationXY * scale;
        float x1 = -rotationX * scale + rotationYZ * scale;
        float y1 = rotationXZ * scale;
        float z1 = -rotationZ * scale + rotationXY * scale;
        float x2 = rotationX * scale + rotationYZ * scale;
        float y2 = rotationXZ * scale;
        float z2 = rotationZ * scale + rotationXY * scale;
        float x3 = rotationX * scale - rotationYZ * scale;
        float y3 = -rotationXZ * scale;
        float z3 = rotationZ * scale - rotationXY * scale;

        if (this.particleAngle != 0.0F) {
            float angle = this.particleAngle + (this.particleAngle - this.prevParticleAngle) * partialTicks;
            float qW = MathHelper.cos(angle * 0.5F);
            float sin = MathHelper.sin(angle * 0.5F);
            Vec3d camera = Particle.cameraViewDir;
            float qX = (float) camera.x * sin;
            float qY = (float) camera.y * sin;
            float qZ = (float) camera.z * sin;
            float qMagnitude = qW * qW - qX * qX - qY * qY - qZ * qZ;
            float qScale = 2.0F * qW;

            float dot = 2.0F * (qX * x0 + qY * y0 + qZ * z0);
            float rotatedX = qX * dot + x0 * qMagnitude + (qY * z0 - qZ * y0) * qScale;
            float rotatedY = qY * dot + y0 * qMagnitude + (qZ * x0 - qX * z0) * qScale;
            float rotatedZ = qZ * dot + z0 * qMagnitude + (qX * y0 - qY * x0) * qScale;
            x0 = rotatedX;
            y0 = rotatedY;
            z0 = rotatedZ;

            dot = 2.0F * (qX * x1 + qY * y1 + qZ * z1);
            rotatedX = qX * dot + x1 * qMagnitude + (qY * z1 - qZ * y1) * qScale;
            rotatedY = qY * dot + y1 * qMagnitude + (qZ * x1 - qX * z1) * qScale;
            rotatedZ = qZ * dot + z1 * qMagnitude + (qX * y1 - qY * x1) * qScale;
            x1 = rotatedX;
            y1 = rotatedY;
            z1 = rotatedZ;

            dot = 2.0F * (qX * x2 + qY * y2 + qZ * z2);
            rotatedX = qX * dot + x2 * qMagnitude + (qY * z2 - qZ * y2) * qScale;
            rotatedY = qY * dot + y2 * qMagnitude + (qZ * x2 - qX * z2) * qScale;
            rotatedZ = qZ * dot + z2 * qMagnitude + (qX * y2 - qY * x2) * qScale;
            x2 = rotatedX;
            y2 = rotatedY;
            z2 = rotatedZ;

            dot = 2.0F * (qX * x3 + qY * y3 + qZ * z3);
            rotatedX = qX * dot + x3 * qMagnitude + (qY * z3 - qZ * y3) * qScale;
            rotatedY = qY * dot + y3 * qMagnitude + (qZ * x3 - qX * z3) * qScale;
            rotatedZ = qZ * dot + z3 * qMagnitude + (qX * y3 - qY * x3) * qScale;
            x3 = rotatedX;
            y3 = rotatedY;
            z3 = rotatedZ;
        }

        this.celeritas$writeQuad(buffer,
                x + x0, y + y0, z + z0, maxU, maxV,
                x + x1, y + y1, z + z1, maxU, minV,
                x + x2, y + y2, z + z2, minU, minV,
                x + x3, y + y3, z + z3, minU, maxV,
                brightness, lightX, lightY);
    }

    @Unique
    private void celeritas$renderParticleVanilla(BufferBuilder buffer, float partialTicks,
                                                   float rotationX, float rotationXZ, float rotationZ,
                                                   float rotationYZ, float rotationXY) {
        float minU = (float) this.particleTextureIndexX / 16.0F;
        float maxU = minU + 0.0624375F;
        float minV = (float) this.particleTextureIndexY / 16.0F;
        float maxV = minV + 0.0624375F;
        float scale = 0.1F * this.particleScale;

        if (this.particleTexture != null) {
            minU = this.particleTexture.getMinU();
            maxU = this.particleTexture.getMaxU();
            minV = this.particleTexture.getMinV();
            maxV = this.particleTexture.getMaxV();
        }

        float x = (float) (this.prevPosX + (this.posX - this.prevPosX) * partialTicks - Particle.interpPosX);
        float y = (float) (this.prevPosY + (this.posY - this.prevPosY) * partialTicks - Particle.interpPosY);
        float z = (float) (this.prevPosZ + (this.posZ - this.prevPosZ) * partialTicks - Particle.interpPosZ);
        int brightness = this.getBrightnessForRender(partialTicks);
        int lightX = brightness >> 16 & 65535;
        int lightY = brightness & 65535;

        Vec3d[] vertices = new Vec3d[] {
                new Vec3d(-rotationX * scale - rotationYZ * scale, -rotationXZ * scale,
                        -rotationZ * scale - rotationXY * scale),
                new Vec3d(-rotationX * scale + rotationYZ * scale, rotationXZ * scale,
                        -rotationZ * scale + rotationXY * scale),
                new Vec3d(rotationX * scale + rotationYZ * scale, rotationXZ * scale,
                        rotationZ * scale + rotationXY * scale),
                new Vec3d(rotationX * scale - rotationYZ * scale, -rotationXZ * scale,
                        rotationZ * scale - rotationXY * scale)
        };

        if (this.particleAngle != 0.0F) {
            float angle = this.particleAngle + (this.particleAngle - this.prevParticleAngle) * partialTicks;
            float qW = MathHelper.cos(angle * 0.5F);
            float sin = MathHelper.sin(angle * 0.5F);
            Vec3d axis = new Vec3d(Particle.cameraViewDir.x * sin,
                    Particle.cameraViewDir.y * sin,
                    Particle.cameraViewDir.z * sin);

            for (int i = 0; i < 4; i++) {
                vertices[i] = axis.scale(2.0D * vertices[i].dotProduct(axis))
                        .add(vertices[i].scale(qW * qW - axis.dotProduct(axis)))
                        .add(axis.crossProduct(vertices[i]).scale(2.0F * qW));
            }
        }

        this.celeritas$writeVanillaVertex(buffer, x + vertices[0].x, y + vertices[0].y,
                z + vertices[0].z, maxU, maxV, lightX, lightY);
        this.celeritas$writeVanillaVertex(buffer, x + vertices[1].x, y + vertices[1].y,
                z + vertices[1].z, maxU, minV, lightX, lightY);
        this.celeritas$writeVanillaVertex(buffer, x + vertices[2].x, y + vertices[2].y,
                z + vertices[2].z, minU, minV, lightX, lightY);
        this.celeritas$writeVanillaVertex(buffer, x + vertices[3].x, y + vertices[3].y,
                z + vertices[3].z, minU, maxV, lightX, lightY);
    }

    @Unique
    private void celeritas$writeQuad(BufferBuilder buffer,
                                      float x0, float y0, float z0, float u0, float v0,
                                      float x1, float y1, float z1, float u1, float v1,
                                      float x2, float y2, float z2, float u2, float v2,
                                      float x3, float y3, float z3, float u3, float v3,
                                      int brightness, int lightX, int lightY) {
        if (buffer.getVertexFormat() != DefaultVertexFormats.PARTICLE_POSITION_TEX_COLOR_LMAP
                || buffer.getVertexFormat().getIntegerSize() != 7) {
            this.celeritas$writeVertex(buffer, x0, y0, z0, u0, v0, lightX, lightY);
            this.celeritas$writeVertex(buffer, x1, y1, z1, u1, v1, lightX, lightY);
            this.celeritas$writeVertex(buffer, x2, y2, z2, u2, v2, lightX, lightY);
            this.celeritas$writeVertex(buffer, x3, y3, z3, u3, v3, lightX, lightY);
            return;
        }

        int red = (int) (this.particleRed * 255.0F);
        int green = (int) (this.particleGreen * 255.0F);
        int blue = (int) (this.particleBlue * 255.0F);
        int alpha = (int) (this.particleAlpha * 255.0F);
        int color = (alpha & 255) << 24 | (blue & 255) << 16 | (green & 255) << 8 | red & 255;
        int[] data = celeritas$particleQuad;

        celeritas$writePackedVertex(data, 0, x0, y0, z0, u0, v0, color, brightness);
        celeritas$writePackedVertex(data, 7, x1, y1, z1, u1, v1, color, brightness);
        celeritas$writePackedVertex(data, 14, x2, y2, z2, u2, v2, color, brightness);
        celeritas$writePackedVertex(data, 21, x3, y3, z3, u3, v3, color, brightness);
        buffer.addVertexData(data);
    }

    @Unique
    private static void celeritas$writePackedVertex(int[] data, int offset,
                                                     float x, float y, float z, float u, float v,
                                                     int color, int brightness) {
        data[offset] = Float.floatToRawIntBits(x);
        data[offset + 1] = Float.floatToRawIntBits(y);
        data[offset + 2] = Float.floatToRawIntBits(z);
        data[offset + 3] = Float.floatToRawIntBits(u);
        data[offset + 4] = Float.floatToRawIntBits(v);
        data[offset + 5] = color;
        data[offset + 6] = brightness;
    }

    @Unique
    private void celeritas$writeVertex(BufferBuilder buffer, float x, float y, float z,
                                        float u, float v, int lightX, int lightY) {
        buffer.pos(x, y, z)
                .tex(u, v)
                .color(this.particleRed, this.particleGreen, this.particleBlue, this.particleAlpha)
                .lightmap(lightX, lightY)
                .endVertex();
    }

    @Unique
    private void celeritas$writeVanillaVertex(BufferBuilder buffer, double x, double y, double z,
                                               float u, float v, int lightX, int lightY) {
        buffer.pos(x, y, z)
                .tex(u, v)
                .color(this.particleRed, this.particleGreen, this.particleBlue, this.particleAlpha)
                .lightmap(lightX, lightY)
                .endVertex();
    }
}
