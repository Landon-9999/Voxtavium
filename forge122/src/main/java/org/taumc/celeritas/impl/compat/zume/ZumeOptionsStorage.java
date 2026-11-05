package org.taumc.celeritas.impl.compat.zume;

import net.minecraftforge.fml.common.Loader;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.options.structure.OptionStorage;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

public final class ZumeOptionsStorage implements OptionStorage<ZumeOptionsStorage> {
    public enum Setting {
        CINEMATIC_ZOOM("isCinematicZoomEnabled", boolean.class),
        SENSITIVITY_FLOOR("mouseSensitivityFloor", double.class),
        ZOOM_SPEED("zoomSpeed", short.class),
        SCROLL_ZOOM("isZoomScrollingEnabled", boolean.class),
        SMOOTHNESS("zoomSmoothnessMilliseconds", short.class),
        ANIMATION_EASING("animationEasingExponent", double.class),
        ZOOM_EASING("zoomEasingExponent", double.class),
        DEFAULT_ZOOM("defaultZoom", double.class),
        FIRST_PERSON_TOGGLE("isFirstPersonToggleModeEnabled", boolean.class),
        THIRD_PERSON_TOGGLE("isThirdPersonToggleModeEnabled", boolean.class),
        MINIMUM_FOV("minimumFOV", double.class),
        MAXIMUM_DISTANCE("maximumThirdPersonZoomBlocks", double.class),
        MINIMUM_DISTANCE("minimumThirdPersonZoomBlocks", double.class);

        private final String fieldName;
        private final Class<?> type;

        Setting(String fieldName, Class<?> type) {
            this.fieldName = fieldName;
            this.type = type;
        }
    }

    private final Method getSnapshot;
    private final Method replaceConfig;
    private final Field[] fields;
    private final Object[] originalValues;
    private Object draft;

    private ZumeOptionsStorage(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> apiClass = Class.forName("dev.nolij.zume.api.config.v1.ZumeConfigAPI", false, loader);
        Class<?> configClass = Class.forName("dev.nolij.zume.api.config.v1.ZumeConfig", false, loader);
        this.getSnapshot = apiClass.getMethod("getSnapshot");
        this.replaceConfig = apiClass.getMethod("replaceConfig", configClass);
        if (!Modifier.isStatic(this.getSnapshot.getModifiers()) || this.getSnapshot.getReturnType() != configClass
                || !Modifier.isStatic(this.replaceConfig.getModifiers()) || this.replaceConfig.getReturnType() != void.class) {
            throw new NoSuchMethodException("Unexpected Zume config API signature");
        }

        Setting[] settings = Setting.values();
        this.fields = new Field[settings.length];
        this.originalValues = new Object[settings.length];
        for (Setting setting : settings) {
            Field field = configClass.getField(setting.fieldName);
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers()) || field.getType() != setting.type) {
                throw new NoSuchFieldException("Unexpected Zume config field: " + setting.fieldName);
            }
            this.fields[setting.ordinal()] = field;
        }
        this.draft = this.getSnapshot.invoke(null);
        this.rememberValues();
    }

    public static ZumeOptionsStorage create() {
        if (!Loader.isModLoaded("zume")) {
            return null;
        }
        try {
            return new ZumeOptionsStorage(ZumeOptionsStorage.class.getClassLoader());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            CeleritasVintage.logger().warn("Zume menu integration is unavailable: {}", exception.toString());
            return null;
        }
    }

    @Override
    public ZumeOptionsStorage getData() {
        return this;
    }

    private Object get(Setting setting) {
        try {
            return this.fields[setting.ordinal()].get(this.draft);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("Unable to read Zume setting " + setting.fieldName, exception);
        }
    }

    public boolean getBoolean(Setting setting) {
        return (Boolean) this.get(setting);
    }

    public int getShort(Setting setting) {
        return ((Number) this.get(setting)).intValue();
    }

    public double getDouble(Setting setting) {
        return ((Number) this.get(setting)).doubleValue();
    }

    public void set(Setting setting, Object value) {
        try {
            this.fields[setting.ordinal()].set(this.draft, value);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("Unable to update Zume setting " + setting.fieldName, exception);
        }
    }

    private void rememberValues() throws IllegalAccessException {
        for (int i = 0; i < this.fields.length; i++) {
            this.originalValues[i] = this.fields[i].get(this.draft);
        }
    }

    @Override
    public void save() {
        try {
            Object replacement = this.getSnapshot.invoke(null);
            for (int i = 0; i < this.fields.length; i++) {
                Object value = this.fields[i].get(this.draft);
                if (!value.equals(this.originalValues[i])) {
                    this.fields[i].set(replacement, value);
                }
            }
            this.replaceConfig.invoke(null, replacement);
            this.draft = replacement;
            this.rememberValues();
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new IllegalStateException("Unable to save Zume settings", cause);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to save Zume settings", exception);
        }
    }
}
