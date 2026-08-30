package org.taumc.celeritas.late.mixin.compat.biomesoplenty;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.impl.compat.biomesoplenty.BiomesOPlentyFogBiomeCache;

import java.lang.ref.WeakReference;

@Pseudo
@Mixin(targets = "biomesoplenty.common.handler.FogEventHandler", remap = false)
public abstract class BiomesOPlentyFogEventHandlerMixin {
    @Unique
    private WeakReference<World> celeritas$fogResultWorld = new WeakReference<>(null);

    @Unique
    private long celeritas$fogResultTick;

    @Unique
    private long celeritas$fogResultX;

    @Unique
    private long celeritas$fogResultZ;

    @Unique
    private int celeritas$fogResultInputDistance;

    @Unique
    private float celeritas$fogResultDistance;

    @Unique
    private float celeritas$fogResultStart;

    @Unique
    private boolean celeritas$fogResultValid;

    @Inject(method = "onRenderFog", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void celeritas$reuseFogResult(EntityViewRenderEvent.RenderFogEvent event, CallbackInfo ci) {
        if (!CeleritasVintage.options().advanced.useBiomesOPlentyFogBiomeCache) {
            this.celeritas$fogResultValid = false;
            return;
        }

        Entity entity = event.getEntity();
        World world = entity.world;
        long tick = world.getTotalWorldTime();
        long x = Double.doubleToLongBits(entity.posX);
        long z = Double.doubleToLongBits(entity.posZ);
        int inputDistance = Float.floatToIntBits(event.getFarPlaneDistance());

        if (this.celeritas$fogResultValid
                && this.celeritas$fogResultWorld.get() == world
                && this.celeritas$fogResultTick == tick
                && this.celeritas$fogResultX == x
                && this.celeritas$fogResultZ == z
                && this.celeritas$fogResultInputDistance == inputDistance) {
            celeritas$applyFog(event.getFogMode(), this.celeritas$fogResultDistance, this.celeritas$fogResultStart);
            ci.cancel();
            return;
        }

        if (this.celeritas$fogResultWorld.get() != world) {
            this.celeritas$fogResultWorld = new WeakReference<>(world);
        }
        this.celeritas$fogResultTick = tick;
        this.celeritas$fogResultX = x;
        this.celeritas$fogResultZ = z;
        this.celeritas$fogResultInputDistance = inputDistance;
        this.celeritas$fogResultValid = false;
    }

    @Redirect(method = "onRenderFog", at = @At(value = "INVOKE",
            target = "Lbiomesoplenty/common/handler/FogEventHandler;renderFog(IFF)V"),
            remap = false, require = 0)
    private void celeritas$recordFogResult(int fogMode, float distance, float start) {
        if (CeleritasVintage.options().advanced.useBiomesOPlentyFogBiomeCache
                && this.celeritas$fogResultWorld.get() != null) {
            this.celeritas$fogResultDistance = distance;
            this.celeritas$fogResultStart = start;
            this.celeritas$fogResultValid = true;
        }
        celeritas$applyFog(fogMode, distance, start);
    }

    @Unique
    private static void celeritas$applyFog(int fogMode, float distance, float start) {
        if (fogMode < 0) {
            GL11.glFogf(GL11.GL_FOG_START, 0.0F);
            GL11.glFogf(GL11.GL_FOG_END, distance);
        } else {
            GL11.glFogf(GL11.GL_FOG_START, distance * start);
            GL11.glFogf(GL11.GL_FOG_END, distance);
        }
    }

    @Redirect(method = "onRenderFog", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getBiome(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/world/biome/Biome;",
            remap = true), remap = false, require = 0)
    private Biome celeritas$cacheFogDensityBiome(World world, BlockPos pos) {
        return BiomesOPlentyFogBiomeCache.getBiome(world, pos);
    }

    @Redirect(method = "getFogBlendColour", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getBiome(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/world/biome/Biome;",
            remap = true), remap = false, require = 0)
    private static Biome celeritas$cacheFogColorBiome(World world, BlockPos pos) {
        return BiomesOPlentyFogBiomeCache.getBiome(world, pos);
    }

    @Redirect(method = "getFogBlendColorWater", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/World;getBiome(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/world/biome/Biome;",
            remap = true), remap = false, require = 0)
    private static Biome celeritas$cacheWaterFogColorBiome(World world, BlockPos pos) {
        return BiomesOPlentyFogBiomeCache.getBiome(world, pos);
    }
}
