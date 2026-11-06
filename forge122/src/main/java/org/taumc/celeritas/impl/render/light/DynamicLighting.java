package org.taumc.celeritas.impl.render.light;

import java.util.ArrayList;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityMinecartTNT;
import net.minecraft.entity.item.EntityTNTPrimed;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.monster.EntityBlaze;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.EntityMagmaCube;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.projectile.EntityFireball;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.mixin.core.render.FireballLightAccessor;

public final class DynamicLighting {
    private static final EntityEquipmentSlot[] ARMOR_SLOTS = {
            EntityEquipmentSlot.HEAD, EntityEquipmentSlot.CHEST, EntityEquipmentSlot.LEGS, EntityEquipmentSlot.FEET
    };
    private static final DynamicLightFrame FRAME = new DynamicLightFrame();
    private static final ArrayList<Entity> CANDIDATES = new ArrayList<>();
    private static WorldClient candidateWorld;
    private static boolean candidatesValid;
    private static volatile Thread renderThread;
    private static int lightQueryDepth;
    private static int staticLightQueryDepth;

    private DynamicLighting() {
    }

    public static DynamicLightFrame frame() {
        return FRAME;
    }

    public static boolean isEnabled() {
        return CeleritasVintage.options().quality.dynamicLighting
                && !CeleritasShadersApi.getInstance().isShaderPackInUse();
    }

    public static int getCombinedLight(World world, double x, double y, double z, int packedLight) {
        if (!canSample(world)) {
            return packedLight;
        }
        return FRAME.getCombinedLight(x, y, z, packedLight);
    }

    public static int beginLightQueries(World world) {
        return canSample(world) ? lightQueryDepth++ : -1;
    }

    public static void endLightQueries(int token) {
        if (token >= 0) {
            lightQueryDepth = token;
        }
    }

    public static int beginStaticLightQueries() {
        return lightQueryDepth != 0 && Thread.currentThread() == renderThread ? staticLightQueryDepth++ : -1;
    }

    public static void endStaticLightQueries(int token) {
        if (token >= 0) {
            staticLightQueryDepth = token;
        }
    }

    public static int getQueriedLight(World world, BlockPos pos, int packedLight) {
        if (lightQueryDepth == 0 || Thread.currentThread() != renderThread || staticLightQueryDepth != 0) {
            return packedLight;
        }
        return getCombinedLight(world, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, packedLight);
    }

    private static boolean canSample(World world) {
        return world == candidateWorld && Thread.currentThread() == renderThread
                && FRAME.getLightCount() != 0 && isEnabled()
                && !ShadowRenderingState.areShadowsCurrentlyBeingRendered();
    }

    public static void tick(WorldClient world) {
        if (world == null || world != candidateWorld || !isEnabled()) {
            clear();
        } else {
            invalidateSources();
        }
    }

    public static void invalidateSources() {
        candidatesValid = false;
    }

    public static void prepare(WorldClient world, Entity viewEntity, float partialTicks) {
        if (world == null || viewEntity == null || viewEntity.world != world || !isEnabled()) {
            clear();
            return;
        }

        Thread currentThread = Thread.currentThread();
        if (renderThread != currentThread) {
            renderThread = currentThread;
        }

        FRAME.reset(interpolate(viewEntity.lastTickPosX, viewEntity.posX, partialTicks),
                interpolate(viewEntity.lastTickPosY, viewEntity.posY, partialTicks),
                interpolate(viewEntity.lastTickPosZ, viewEntity.posZ, partialTicks));

        if (candidateWorld != world) {
            CANDIDATES.clear();
            candidateWorld = world;
            candidatesValid = false;
        }
        if (!candidatesValid) {
            refreshCandidates(world);
        }

        for (int i = 0; i < CANDIDATES.size(); i++) {
            Entity entity = CANDIDATES.get(i);
            if (!isSourcePresent(world, entity)) {
                continue;
            }
            int luminance = getEmission(entity, partialTicks);
            if (luminance <= 0) {
                continue;
            }
            double height = entity instanceof EntityLivingBase
                    ? Math.max(0.0F, entity.getEyeHeight() - 0.3F) : entity.height * 0.5;
            FRAME.offer(interpolate(entity.lastTickPosX, entity.posX, partialTicks),
                    interpolate(entity.lastTickPosY, entity.posY, partialTicks) + height,
                    interpolate(entity.lastTickPosZ, entity.posZ, partialTicks), luminance);
        }
    }

    public static void clear() {
        FRAME.reset(0.0, 0.0, 0.0);
        CANDIDATES.clear();
        candidateWorld = null;
        candidatesValid = false;
    }

    private static void refreshCandidates(WorldClient world) {
        CANDIDATES.clear();
        for (int i = 0; i < world.loadedEntityList.size(); i++) {
            Entity entity = world.loadedEntityList.get(i);
            if (entity instanceof EntityLivingBase || entity instanceof EntityItem
                    || entity instanceof EntityFireball || entity instanceof EntityTNTPrimed
                    || entity instanceof EntityMinecartTNT || entity instanceof EntityXPOrb
                    || LightSourceDefinitions.getEntityEmission(entity) >= 0 || entity.isBurning()) {
                CANDIDATES.add(entity);
            }
        }
        candidatesValid = true;
    }

    private static boolean isSourcePresent(WorldClient world, Entity entity) {
        return entity.world == world && !entity.isDead
                && (!(entity instanceof EntityLivingBase living) || living.isEntityAlive())
                && (!(entity instanceof EntityPlayer player) || !player.isSpectator())
                && world.getEntityByID(entity.getEntityId()) == entity;
    }

    private static int getEmission(Entity entity, float partialTicks) {
        if (entity.isBurning()) {
            return 15;
        }
        int light = LightSourceDefinitions.getEntityEmission(entity);
        if (light < 0) {
            light = getIntrinsicEmission(entity, partialTicks);
        }
        if (light == 15) {
            return light;
        }
        if (entity instanceof EntityLivingBase living) {
            light = Math.max(light, Math.max(getItemEmission(living.getHeldItemMainhand()),
                    getItemEmission(living.getHeldItemOffhand())));
            for (EntityEquipmentSlot slot : ARMOR_SLOTS) {
                if (light == 15) {
                    break;
                }
                light = Math.max(light, getItemEmission(living.getItemStackFromSlot(slot)));
            }
        } else if (entity instanceof EntityItem item) {
            light = Math.max(light, getItemEmission(item.getItem()));
        }
        return light;
    }

    private static int getIntrinsicEmission(Entity entity, float partialTicks) {
        if (entity instanceof EntityFireball) {
            return ((FireballLightAccessor) entity).celeritas$isFireballFiery() ? 15 : 0;
        }
        if (entity instanceof EntityBlaze) {
            return 10;
        }
        if (entity instanceof EntityMagmaCube) {
            return 13;
        }
        if (entity instanceof EntityCreeper creeper) {
            return creeper.getCreeperFlashIntensity(partialTicks) > 0.0F ? 15 : 0;
        }
        if (entity instanceof EntityTNTPrimed tnt) {
            return tnt.getFuse() > 0 ? 15 : 0;
        }
        if (entity instanceof EntityMinecartTNT cart) {
            return cart.getFuseTicks() > 0 ? 15 : 0;
        }
        return entity instanceof EntityXPOrb ? 8 : 0;
    }

    private static int getItemEmission(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        Item item = stack.getItem();
        int definedLight = LightSourceDefinitions.getItemEmission(item, stack.getMetadata());
        if (definedLight >= 0) {
            return definedLight;
        }
        if (item instanceof ItemBlock blockItem) {
            int metadata = blockItem.getMetadata(stack.getMetadata());
            if (metadata < 0 || metadata > 15) {
                return 0;
            }
            IBlockState state;
            try {
                state = blockItem.getBlock().getStateFromMeta(metadata);
            } catch (IllegalArgumentException | IndexOutOfBoundsException exception) {
                return 0;
            }
            return Math.clamp(state.getLightValue(), 0, 15);
        }
        return 0;
    }

    private static double interpolate(double previous, double current, float partialTicks) {
        return previous + (current - previous) * partialTicks;
    }
}
