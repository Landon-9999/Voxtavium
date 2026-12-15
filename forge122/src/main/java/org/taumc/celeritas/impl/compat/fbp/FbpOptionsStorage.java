package org.taumc.celeritas.impl.compat.fbp;

import net.minecraft.client.Minecraft;
import net.minecraftforge.client.IRenderHandler;
import net.minecraftforge.fml.common.Loader;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.options.structure.OptionStorage;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.EnumMap;

public final class FbpOptionsStorage implements OptionStorage<FbpOptionsStorage> {
    public enum Setting {
        ENABLED("enabled"),
        PARTICLES_PER_AXIS("particlesPerAxis", int.class),
        MIN_AGE("minAge", int.class),
        MAX_AGE("maxAge", int.class),
        INFINITE_DURATION("infiniteDuration"),
        SPAWN_WHILE_FROZEN("spawnWhileFrozen"),
        SCALE("scaleMult", float.class),
        GRAVITY("gravityMult", float.class),
        ROTATION("rotationMult", float.class),
        RANDOM_ROTATION("randomRotation"),
        RANDOM_SCALE("randomizedScale"),
        RANDOM_FADE("randomFadingSpeed"),
        ENTITY_COLLISION("entityCollision"),
        BOUNCE("bounceOffWalls"),
        LOW_TRACTION("lowTraction"),
        WATER_PHYSICS("waterPhysics"),
        SMART_BREAKING("smartBreaking"),
        PLACE_ANIMATION("fancyPlaceAnim"),
        PLACE_PARTICLES("spawnPlaceParticles"),
        FLAME("fancyFlame"),
        SMOKE("fancySmoke"),
        WEATHER("fancyWeather"),
        DYNAMIC_WEATHER("dynamicWeather"),
        WEATHER_DENSITY("weatherParticleDensity", float.class),
        WEATHER_DISTANCE("weatherRenderDistance", float.class);

        private final String fieldName;
        private final Class<?> type;

        Setting(String fieldName) {
            this(fieldName, boolean.class);
        }

        Setting(String fieldName, Class<?> type) {
            this.fieldName = fieldName;
            this.type = type;
        }
    }

    private final EnumMap<Setting, Field> fields = new EnumMap<>(Setting.class);
    private final EnumMap<Setting, Object> changes = new EnumMap<>(Setting.class);
    private final Method setEnabled;
    private final Method writeConfig;
    private final Method reloadMaterials;
    private final Method reloadAnimBlacklist;
    private final Field fancyWeather;
    private final Field originalWeather;

    private FbpOptionsStorage(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> fbp = Class.forName("dev.redstudio.fbp.FBP", false, loader);
        Class<?> handler = Class.forName("dev.redstudio.fbp.handlers.ConfigHandler", false, loader);
        for (Setting setting : Setting.values()) {
            Field field = fbp.getField(setting.fieldName);
            if (!Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers()) || field.getType() != setting.type) {
                throw new NoSuchFieldException(setting.fieldName);
            }
            this.fields.put(setting, field);
        }
        this.fancyWeather = weatherRenderer(fbp, "fancyWeatherRenderer");
        this.originalWeather = weatherRenderer(fbp, "originalWeatherRenderer");
        this.setEnabled = action(fbp, "setEnabled", boolean.class);
        this.writeConfig = action(handler, "writeMainConfig");
        this.reloadMaterials = action(handler, "reloadMaterials");
        this.reloadAnimBlacklist = action(handler, "reloadAnimBlacklist");
    }

    private static Field weatherRenderer(Class<?> fbp, String name) throws NoSuchFieldException {
        Field field = fbp.getField(name);
        if (!Modifier.isStatic(field.getModifiers()) || field.getType() != IRenderHandler.class) {
            throw new NoSuchFieldException(name);
        }
        return field;
    }

    private static Method action(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        Method method = owner.getMethod(name, parameters);
        if (!Modifier.isStatic(method.getModifiers()) || method.getReturnType() != void.class) {
            throw new NoSuchMethodException(name);
        }
        return method;
    }

    @Nullable
    public static FbpOptionsStorage create() {
        if (!Loader.isModLoaded("fbp")) return null;
        try {
            return new FbpOptionsStorage(FbpOptionsStorage.class.getClassLoader());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            CeleritasVintage.logger().warn("FBP menu integration is unavailable: {}", exception.toString());
            return null;
        }
    }

    @Override
    public FbpOptionsStorage getData() {
        return this;
    }

    public Object get(Setting setting) {
        try {
            return this.fields.get(setting).get(null);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("Unable to read FBP setting " + setting.fieldName, exception);
        }
    }

    public void set(Setting setting, Object value) {
        this.changes.put(setting, value);
    }

    private void reconcileLifetime() {
        int min = (int) this.changes.getOrDefault(Setting.MIN_AGE, get(Setting.MIN_AGE));
        int max = (int) this.changes.getOrDefault(Setting.MAX_AGE, get(Setting.MAX_AGE));
        if (min > max) {
            if (this.changes.containsKey(Setting.MAX_AGE)) {
                this.changes.put(Setting.MIN_AGE, max);
            } else {
                this.changes.put(Setting.MAX_AGE, min);
            }
        }
    }

    @Override
    public void save() {
        try {
            if (this.changes.containsKey(Setting.MIN_AGE) || this.changes.containsKey(Setting.MAX_AGE)) {
                this.reconcileLifetime();
            }
            var world = Minecraft.getMinecraft().world;
            for (var entry : this.changes.entrySet()) {
                if (entry.getKey() != Setting.ENABLED || world == null) {
                    this.fields.get(entry.getKey()).set(null, entry.getValue());
                }
            }
            if (this.changes.containsKey(Setting.WATER_PHYSICS)) this.reloadMaterials.invoke(null);
            if (this.changes.containsKey(Setting.PLACE_ANIMATION)) this.reloadAnimBlacklist.invoke(null);
            if (world != null) {
                if (this.changes.containsKey(Setting.ENABLED)) {
                    this.setEnabled.invoke(null, this.changes.get(Setting.ENABLED));
                } else if (this.changes.containsKey(Setting.WEATHER) && (boolean) get(Setting.ENABLED)) {
                    Field renderer = (boolean) get(Setting.WEATHER) ? this.fancyWeather : this.originalWeather;
                    world.provider.setWeatherRenderer((IRenderHandler) renderer.get(null));
                }
            }
            this.writeConfig.invoke(null);
            this.changes.clear();
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to save FBP settings", exception);
        }
    }
}
