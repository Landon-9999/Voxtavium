package org.taumc.celeritas.impl.render.light;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import net.minecraft.client.Minecraft;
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
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.world.World;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.v0.CeleritasShadersApi;
import org.taumc.celeritas.impl.render.light.LightSourceDefinitions.ItemEmission;
import org.taumc.celeritas.mixin.core.render.FireballLightAccessor;

public final class DynamicLighting {
    private static final EntityEquipmentSlot[] ARMOR_SLOTS = {
            EntityEquipmentSlot.HEAD, EntityEquipmentSlot.CHEST, EntityEquipmentSlot.LEGS, EntityEquipmentSlot.FEET
    };
    private static final int[] SOURCE_LEVELS = new int[ARMOR_SLOTS.length + 3];
    private static final float[] SOURCE_RADII = new float[ARMOR_SLOTS.length + 3];
    private static final int EQUIPMENT_SLOTS = ARMOR_SLOTS.length + 2;
    private static final IdentityHashMap<ItemBlock, BlockEmission> BLOCK_EMISSIONS = new IdentityHashMap<>();
    private static final ItemEmission[] BLOCK_LEVELS = new ItemEmission[16];
    private static ItemEmission[] equipment = new ItemEmission[0];
    private static byte[] equipmentCounts = new byte[0];
    private static long sourceGeneration;
    private static final DynamicLightFrame FRAME = new DynamicLightFrame();
    private static final ArrayList<Entity> CANDIDATES = new ArrayList<>();
    private static WorldClient candidateWorld;
    private static boolean candidatesValid;
    private static volatile Thread renderThread;
    private static int lightQueryDepth;
    private static int staticLightQueryDepth;
    private static int lightCapacity = DynamicLightFrame.MAX_LIGHTS;

    static {
        for (int i = 1; i < BLOCK_LEVELS.length; i++) {
            BLOCK_LEVELS[i] = new ItemEmission(i, DynamicLightFrame.DEFAULT_LIGHT_RADIUS);
        }
    }

    private DynamicLighting() {
    }

    public static DynamicLightFrame frame() {
        return FRAME;
    }

    public static void setLightCapacity(int capacity) {
        int clamped = DynamicLightFrame.clampLightLimit(capacity);
        if (lightCapacity != clamped) {
            lightCapacity = clamped;
            clear();
        }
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

    public static boolean hasActiveReceiverQueries() {
        return lightQueryDepth != 0 && staticLightQueryDepth == 0 && Thread.currentThread() == renderThread;
    }

    public static int getQueriedLight(World world, BlockPos pos, int packedLight) {
        if (!hasActiveReceiverQueries()) {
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

        var options = CeleritasVintage.options().quality;
        double cameraX = interpolate(viewEntity.lastTickPosX, viewEntity.posX, viewEntity.ticksExisted, partialTicks);
        double cameraY = interpolate(viewEntity.lastTickPosY, viewEntity.posY, viewEntity.ticksExisted, partialTicks);
        double cameraZ = interpolate(viewEntity.lastTickPosZ, viewEntity.posZ, viewEntity.ticksExisted, partialTicks);
        double distanceWeight = MathHelper.clamp(Minecraft.getMinecraft().gameSettings.renderDistanceChunks / 8.0, 1.0, 2.5);
        Entity.setRenderDistanceWeight(distanceWeight);
        FRAME.reset(cameraX, cameraY, cameraZ,
                Math.min(options.dynamicLightLimit, lightCapacity),
                64.0 * distanceWeight);

        if (candidateWorld != world) {
            BLOCK_EMISSIONS.clear();
            candidateWorld = world;
            candidatesValid = false;
        }
        if (!candidatesValid) {
            refreshCandidates(world, options.dynamicLightNonItemSources);
        }

        for (int i = 0; i < CANDIDATES.size(); i++) {
            Entity entity = CANDIDATES.get(i);
            if (equipmentCounts[i] == 0 && !options.dynamicLightNonItemSources && !(entity instanceof EntityPlayer)) continue;
            if (!isSourcePresent(world, entity)) continue;
            double height = entity instanceof EntityLivingBase
                    ? Math.max(0.0F, entity.getEyeHeight() - 0.3F) : entity.height * 0.5;
            double x = interpolate(entity.lastTickPosX, entity.posX, entity.ticksExisted, partialTicks);
            double y = interpolate(entity.lastTickPosY, entity.posY, entity.ticksExisted, partialTicks) + height;
            double z = interpolate(entity.lastTickPosZ, entity.posZ, entity.ticksExisted, partialTicks);
            if (!FRAME.accepts(x, y, z) || !entity.isInRangeToRender3d(cameraX, cameraY, cameraZ)) continue;
            int emissionCount = collectEmission(i, entity, partialTicks, options.dynamicLightNonItemSources);
            for (int profile = 0; profile < emissionCount; profile++) {
                FRAME.offer(x, y, z, SOURCE_LEVELS[profile], SOURCE_RADII[profile]);
            }
        }
    }

    public static void clear() {
        if (candidateWorld == null && FRAME.getLightCount() == 0) return;
        FRAME.reset(0.0, 0.0, 0.0, DynamicLightFrame.DEFAULT_LIGHT_LIMIT, 0.0);
        CANDIDATES.clear();
        BLOCK_EMISSIONS.clear();
        candidateWorld = null;
        candidatesValid = false;
    }

    private static void refreshCandidates(WorldClient world, boolean nonItemSources) {
        CANDIDATES.clear();
        for (int i = 0; i < world.loadedEntityList.size(); i++) {
            Entity entity = world.loadedEntityList.get(i);
            if (entity instanceof EntityLivingBase || entity instanceof EntityItem
                    || nonItemSources && (entity instanceof EntityFireball || entity instanceof EntityTNTPrimed
                    || entity instanceof EntityMinecartTNT || entity instanceof EntityXPOrb
                    || LightSourceDefinitions.getEntityEmission(entity) >= 0 || entity.isBurning())) {
                CANDIDATES.add(entity);
            }
        }
        sourceGeneration++;
        int size = CANDIDATES.size();
        if (equipmentCounts.length < size) {
            int capacity = Math.max(size, equipmentCounts.length * 2);
            equipmentCounts = new byte[capacity];
            equipment = new ItemEmission[capacity * EQUIPMENT_SLOTS];
        }
        Arrays.fill(equipmentCounts, 0, size, (byte) -1);
        candidatesValid = true;
    }

    private static boolean isSourcePresent(WorldClient world, Entity entity) {
        return entity.world == world && !entity.isDead
                && (!(entity instanceof EntityLivingBase living) || living.isEntityAlive())
                && (!(entity instanceof EntityPlayer player) || !player.isSpectator())
                && world.getEntityByID(entity.getEntityId()) == entity;
    }

    private static int collectEmission(int index, Entity entity, float partialTicks, boolean nonItemSources) {
        int count = 0;
        if (nonItemSources) {
            int light = entity.isBurning() ? 15 : LightSourceDefinitions.getEntityEmission(entity);
            if (light < 0) {
                light = getIntrinsicEmission(entity, partialTicks);
            }
            count = addEmission(count, light, DynamicLightFrame.DEFAULT_LIGHT_RADIUS);
        }
        if (entity instanceof EntityLivingBase living) {
            boolean liveHands = living instanceof EntityPlayer;
            if (liveHands) {
                count = addItemEmission(count, itemEmission(living.getHeldItemMainhand()));
                count = addItemEmission(count, itemEmission(living.getHeldItemOffhand()));
            }
            int start = index * EQUIPMENT_SLOTS;
            if (equipmentCounts[index] < 0) {
                int end = start;
                if (!liveHands) {
                    end = cacheSlot(end, living.getHeldItemMainhand());
                    end = cacheSlot(end, living.getHeldItemOffhand());
                }
                for (EntityEquipmentSlot slot : ARMOR_SLOTS) {
                    end = cacheSlot(end, living.getItemStackFromSlot(slot));
                }
                equipmentCounts[index] = (byte) (end - start);
            }
            for (int i = start, end = start + equipmentCounts[index]; i < end; i++) {
                ItemEmission emission = equipment[i];
                count = addEmission(count, emission.light(), emission.radius());
            }
        } else if (entity instanceof EntityItem item) {
            count = addItemEmission(count, itemEmission(item.getItem()));
        }
        return count;
    }

    private static int addEmission(int count, int light, float radius) {
        if (light <= 0) {
            return count;
        }
        for (int i = 0; i < count;) {
            if (SOURCE_LEVELS[i] >= light && SOURCE_RADII[i] >= radius) {
                return count;
            }
            if (light >= SOURCE_LEVELS[i] && radius >= SOURCE_RADII[i]) {
                count--;
                SOURCE_LEVELS[i] = SOURCE_LEVELS[count];
                SOURCE_RADII[i] = SOURCE_RADII[count];
            } else {
                i++;
            }
        }
        SOURCE_LEVELS[count] = light;
        SOURCE_RADII[count] = radius;
        return count + 1;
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

    private static int cacheSlot(int index, ItemStack stack) {
        ItemEmission emission = itemEmission(stack);
        if (emission != null && emission.light() > 0) equipment[index++] = emission;
        return index;
    }

    private static int addItemEmission(int count, ItemEmission emission) {
        return emission == null ? count : addEmission(count, emission.light(), emission.radius());
    }

    private static ItemEmission itemEmission(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var item = stack.getItem();
        int damage = stack.getMetadata();
        ItemEmission emission = LightSourceDefinitions.getItemEmission(item, damage);
        if (emission != null || !(item instanceof ItemBlock blockItem)) return emission;
        int metadata = blockItem.getMetadata(damage);
        if (metadata < 0 || metadata > 15) return null;
        return BLOCK_EMISSIONS.computeIfAbsent(blockItem, ignored -> new BlockEmission()).get(blockItem, metadata);
    }

    private static final class BlockEmission {
        private final byte[] levels = new byte[16];
        private long generation = -1;

        ItemEmission get(ItemBlock item, int metadata) {
            if (this.generation != sourceGeneration) {
                Arrays.fill(this.levels, (byte) -1);
                this.generation = sourceGeneration;
            }
            int level = this.levels[metadata];
            if (level < 0) {
                try {
                    level = Math.clamp(item.getBlock().getStateFromMeta(metadata).getLightValue(), 0, 15);
                } catch (IllegalArgumentException | IndexOutOfBoundsException exception) {
                    level = 0;
                }
                this.levels[metadata] = (byte) level;
            }
            return BLOCK_LEVELS[level];
        }
    }

    private static double interpolate(double previous, double current, int ticksExisted, float partialTicks) {
        return ticksExisted == 0 ? current : previous + (current - previous) * partialTicks;
    }
}
