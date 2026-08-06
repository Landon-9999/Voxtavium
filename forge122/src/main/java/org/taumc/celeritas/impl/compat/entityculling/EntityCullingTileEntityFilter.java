package org.taumc.celeritas.impl.compat.entityculling;

import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.fml.common.Loader;
import org.taumc.celeritas.CeleritasVintage;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class EntityCullingTileEntityFilter {
    private static final byte PASS_0 = 1;
    private static final byte PASS_1 = 2;
    private static final boolean ENABLED = Loader.isModLoaded("entityculling");
    private static final RenderListAccess RENDER_LIST_ACCESS = RenderListAccess.create();
    private static final CullStateAccess CULL_STATE_ACCESS = CullStateAccess.create();
    private static final EligibilityAccess ELIGIBILITY_ACCESS = EligibilityAccess.create();
    private static final Deque<FilterFrame> FRAMES = new ArrayDeque<>();
    private static final Deque<FilterFrame> FREE_FRAMES = new ArrayDeque<>();
    private static final Set<Object> SHADOW_ELIGIBLE = Collections.newSetFromMap(new IdentityHashMap<>());

    private EntityCullingTileEntityFilter() {
    }

    public static boolean isCameraListFilteringEnabled() {
        return ENABLED && RENDER_LIST_ACCESS.isAvailable();
    }

    public static void validateRenderListCompatibility() {
        RENDER_LIST_ACCESS.isAvailable();
    }

    public static boolean isShaderCompatibilityEnabled() {
        return ENABLED && CeleritasVintage.options().advanced.useShaderEntityCullingCompatibility;
    }

    private static void push(@Nullable List<TileEntity> pass0, @Nullable List<TileEntity> pass1,
            boolean shadowPass) {
        FilterFrame frame = FREE_FRAMES.pollLast();
        if (frame == null) {
            frame = new FilterFrame();
        }

        frame.accepted.clear();
        frame.enabled = isCameraListFilteringEnabled() && pass0 != null && pass1 != null;
        frame.shadow = shadowPass;
        if (frame.enabled) {
            addPass(frame.accepted, pass0, PASS_0);
            addPass(frame.accepted, pass1, PASS_1);
        }
        FRAMES.addLast(frame);
    }

    public static void pushFromRenderList(Object renderer, boolean shadowPass) {
        RENDER_LIST_ACCESS.push(renderer, shadowPass);
    }

    public static void pop() {
        FilterFrame frame = FRAMES.pollLast();
        if (frame == null) {
            return;
        }

        frame.accepted.clear();
        frame.enabled = false;
        frame.shadow = false;
        FREE_FRAMES.addLast(frame);
    }

    public static boolean shouldRender(TileEntity tileEntity, int pass) {
        if (!isCameraListFilteringEnabled()) {
            return true;
        }

        FilterFrame frame = FRAMES.peekLast();
        if (frame == null || !frame.enabled) {
            return true;
        }

        Byte acceptedPasses = frame.accepted.get(tileEntity);
        if (acceptedPasses == null) {
            return false;
        }
        if (pass == 0) {
            return (acceptedPasses & PASS_0) != 0;
        }
        if (pass == 1) {
            return (acceptedPasses & PASS_1) != 0;
        }
        return true;
    }

    public static boolean shouldRenderShadow(TileEntity tileEntity) {
        return shouldRenderShadow(tileEntity, -1);
    }

    public static boolean shouldRenderShadow(TileEntity tileEntity, int pass) {
        FilterFrame frame = FRAMES.peekLast();
        if (frame != null && frame.shadow && frame.enabled) {
            Byte acceptedPasses = frame.accepted.get(tileEntity);
            if (acceptedPasses == null) {
                return false;
            }
            if (pass == 0 && (acceptedPasses & PASS_0) == 0) {
                return false;
            }
            if (pass == 1 && (acceptedPasses & PASS_1) == 0) {
                return false;
            }
        }

        return !isShaderCompatibilityEnabled()
                || !CeleritasVintage.options().advanced.cullShaderBlockEntityShadows
                || !CULL_STATE_ACCESS.isCulled(tileEntity);
    }

    public static boolean shouldRenderEntityShadow(Entity entity) {
        return !isShaderCompatibilityEnabled()
                || !CeleritasVintage.options().advanced.cullShaderEntityShadows
                || !CULL_STATE_ACCESS.isCulled(entity);
    }

    public static void beginShadowEligibilityFrame() {
        SHADOW_ELIGIBLE.clear();
    }

    public static void clearShadowEligibility() {
        SHADOW_ELIGIBLE.clear();
    }

    public static void recordShadowEligibility(Object renderable, boolean eligible) {
        if (isShaderCompatibilityEnabled() && eligible) {
            SHADOW_ELIGIBLE.add(renderable);
        }
    }

    public static boolean commitCombinedEligibility(Object renderable, boolean cameraEligible) {
        return isShaderCompatibilityEnabled()
                && !cameraEligible
                && SHADOW_ELIGIBLE.contains(renderable)
                && ELIGIBILITY_ACCESS.setEligible(renderable);
    }

    private static void addPass(Map<TileEntity, Byte> accepted, List<TileEntity> tileEntities, byte pass) {
        for (TileEntity tileEntity : tileEntities) {
            Byte existing = accepted.get(tileEntity);
            accepted.put(tileEntity, existing == null ? pass : (byte)(existing | pass));
        }
    }

    private static final class RenderListAccess {
        private final MethodHandle queueGetter;
        private final MethodHandle pass0Getter;
        private final MethodHandle pass1Getter;
        private boolean available;

        private RenderListAccess(MethodHandle queueGetter, MethodHandle pass0Getter, MethodHandle pass1Getter,
                boolean available) {
            this.queueGetter = queueGetter;
            this.pass0Getter = pass0Getter;
            this.pass1Getter = pass1Getter;
            this.available = available;
        }

        private static RenderListAccess create() {
            if (!ENABLED || !Loader.isModLoaded("renderlib")) {
                return unavailable();
            }

            try {
                ClassLoader classLoader = EntityCullingTileEntityFilter.class.getClassLoader();
                Class<?> rendererClass = Class.forName(
                        "meldexun.renderlib.renderer.tileentity.TileEntityRenderer", false, classLoader);
                Class<?> renderListClass = Class.forName(
                        "meldexun.renderlib.renderer.tileentity.TileEntityRenderList", false, classLoader);
                requireInstanceMethod(rendererClass, "setup", void.class,
                        ICamera.class, float.class, double.class, double.class, double.class);
                requireInstanceMethod(rendererClass, "reset", void.class);

                Field queueField = requireInstanceField(rendererClass, "tileEntityListQueue", Deque.class);
                Field pass0Field = requireInstanceField(renderListClass, "tileEntitiesPass0", List.class);
                Field pass1Field = requireInstanceField(renderListClass, "tileEntitiesPass1", List.class);
                queueField.setAccessible(true);
                pass0Field.setAccessible(true);
                pass1Field.setAccessible(true);

                MethodHandles.Lookup lookup = MethodHandles.lookup();
                MethodType genericGetter = MethodType.methodType(Object.class, Object.class);
                return new RenderListAccess(
                        lookup.unreflectGetter(queueField).asType(genericGetter),
                        lookup.unreflectGetter(pass0Field).asType(genericGetter),
                        lookup.unreflectGetter(pass1Field).asType(genericGetter),
                        true);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
                CeleritasVintage.logger().warn(
                        "Disabling RenderLib tile-entity list compatibility: expected signatures are unavailable ({})",
                        exception.toString());
                return unavailable();
            }
        }

        private static RenderListAccess unavailable() {
            return new RenderListAccess(null, null, null, false);
        }

        private boolean isAvailable() {
            return this.available;
        }

        private void push(Object renderer, boolean shadowPass) {
            if (!this.available) {
                EntityCullingTileEntityFilter.push(null, null, shadowPass);
                return;
            }

            try {
                Object queueValue = this.queueGetter.invokeExact(renderer);
                if (!(queueValue instanceof Deque<?> queue)) {
                    this.disable("tileEntityListQueue is not a deque");
                    EntityCullingTileEntityFilter.push(null, null, shadowPass);
                    return;
                }

                Object renderList = queue.peekLast();
                if (renderList == null) {
                    EntityCullingTileEntityFilter.push(null, null, shadowPass);
                    return;
                }

                List<TileEntity> pass0 = asTileEntityList(this.pass0Getter.invokeExact(renderList));
                List<TileEntity> pass1 = asTileEntityList(this.pass1Getter.invokeExact(renderList));
                if (pass0 == null || pass1 == null) {
                    this.disable("render-list pass fields are not lists");
                    EntityCullingTileEntityFilter.push(null, null, shadowPass);
                    return;
                }

                EntityCullingTileEntityFilter.push(pass0, pass1, shadowPass);
            } catch (Throwable throwable) {
                this.disable(throwable.toString());
                EntityCullingTileEntityFilter.push(null, null, shadowPass);
            }
        }

        @SuppressWarnings("unchecked")
        private static List<TileEntity> asTileEntityList(Object value) {
            return value instanceof List<?> ? (List<TileEntity>) value : null;
        }

        private void disable(String reason) {
            if (this.available) {
                this.available = false;
                CeleritasVintage.logger().warn(
                        "Disabling RenderLib tile-entity list compatibility after access failure: {}", reason);
            }
        }

        private static Field requireInstanceField(Class<?> owner, String name, Class<?> type)
                throws NoSuchFieldException {
            Field field = owner.getDeclaredField(name);
            if (Modifier.isStatic(field.getModifiers()) || !type.isAssignableFrom(field.getType())) {
                throw new NoSuchFieldException(owner.getName() + "." + name);
            }
            return field;
        }

        private static void requireInstanceMethod(Class<?> owner, String name, Class<?> returnType,
                Class<?>... parameterTypes) throws NoSuchMethodException {
            Method method = owner.getDeclaredMethod(name, parameterTypes);
            if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != returnType) {
                throw new NoSuchMethodException(owner.getName() + "." + name);
            }
        }
    }

    private static final class FilterFrame {
        private final Map<TileEntity, Byte> accepted = new IdentityHashMap<>();
        private boolean enabled;
        private boolean shadow;
    }

    private static final class CullStateAccess {
        private final MethodHandle isCulled;
        private boolean available;

        private CullStateAccess(MethodHandle isCulled) {
            this.isCulled = isCulled;
            this.available = true;
        }

        private static CullStateAccess create() {
            if (!ENABLED) {
                return unavailable();
            }

            try {
                Class<?> cullableClass = Class.forName("meldexun.entityculling.util.ICullable");
                MethodHandle isCulled = MethodHandles.publicLookup()
                        .findVirtual(cullableClass, "isCulled", MethodType.methodType(boolean.class))
                        .asType(MethodType.methodType(boolean.class, Object.class));
                return new CullStateAccess(isCulled);
            } catch (ReflectiveOperationException e) {
                return unavailable();
            }
        }

        private static CullStateAccess unavailable() {
            CullStateAccess access = new CullStateAccess(null);
            access.available = false;
            return access;
        }

        private boolean isCulled(Object renderable) {
            if (!this.available) {
                return false;
            }

            try {
                return (boolean) this.isCulled.invokeExact(renderable);
            } catch (Throwable e) {
                this.available = false;
                return false;
            }
        }
    }

    private static final class EligibilityAccess {
        private final MethodHandle setCanBeOcclusionCulled;
        private boolean available;

        private EligibilityAccess(MethodHandle setCanBeOcclusionCulled) {
            this.setCanBeOcclusionCulled = setCanBeOcclusionCulled;
            this.available = true;
        }

        private static EligibilityAccess create() {
            if (!ENABLED) {
                return unavailable();
            }

            try {
                Class<?> cullableClass = Class.forName("meldexun.entityculling.util.ICullable");
                MethodHandle setter = MethodHandles.publicLookup()
                        .findVirtual(cullableClass, "setCanBeOcclusionCulled",
                                MethodType.methodType(void.class, boolean.class))
                        .asType(MethodType.methodType(void.class, Object.class, boolean.class));
                return new EligibilityAccess(setter);
            } catch (ReflectiveOperationException e) {
                return unavailable();
            }
        }

        private static EligibilityAccess unavailable() {
            EligibilityAccess access = new EligibilityAccess(null);
            access.available = false;
            return access;
        }

        private boolean setEligible(Object renderable) {
            if (!this.available) {
                return false;
            }

            try {
                this.setCanBeOcclusionCulled.invokeExact(renderable, true);
                return true;
            } catch (Throwable e) {
                this.available = false;
                return false;
            }
        }
    }
}
