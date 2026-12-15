package org.taumc.celeritas.impl.gui;

import com.google.common.collect.ImmutableList;
import net.minecraft.util.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.control.ControlValueFormatter;
import org.taumc.celeritas.api.options.control.SliderControl;
import org.taumc.celeritas.api.options.control.TickBoxControl;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.api.options.structure.OptionImpl;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.impl.compat.fbp.FbpOptionsStorage;
import org.taumc.celeritas.impl.compat.fbp.FbpOptionsStorage.Setting;
import org.taumc.celeritas.impl.util.ComponentUtil;

import java.util.Locale;

public final class FbpOptionPage {
    private FbpOptionPage() {
    }

    @Nullable
    public static OptionPage create() {
        FbpOptionsStorage storage = FbpOptionsStorage.create();
        if (storage == null) return null;

        var ticks = ControlValueFormatter.translateVariable("celeritas.options.fbp.ticks");
        return new OptionPage(OptionIdentifier.create("fbp", "settings"),
                ComponentUtil.translatable("celeritas.options.addons.fbp.name"), ImmutableList.of(
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "fbp_particles"))
                        .add(toggle(storage, Setting.ENABLED))
                        .add(integer(storage, Setting.PARTICLES_PER_AXIS, 2, 5,
                                axis -> ComponentUtil.literal(Integer.toString(axis * axis * axis))))
                        .add(integer(storage, Setting.MIN_AGE, 10, 100, ticks))
                        .add(integer(storage, Setting.MAX_AGE, 10, 100, ticks))
                        .add(toggle(storage, Setting.INFINITE_DURATION))
                        .add(toggle(storage, Setting.SPAWN_WHILE_FROZEN))
                        .build(),
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "fbp_appearance"))
                        .add(percent(storage, Setting.SCALE, 75, 125))
                        .add(percent(storage, Setting.ROTATION, 0, 150))
                        .add(toggle(storage, Setting.RANDOM_ROTATION))
                        .add(toggle(storage, Setting.RANDOM_SCALE))
                        .add(toggle(storage, Setting.RANDOM_FADE))
                        .add(toggle(storage, Setting.FLAME))
                        .add(toggle(storage, Setting.SMOKE))
                        .build(),
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "fbp_physics"))
                        .add(percent(storage, Setting.GRAVITY, 5, 300))
                        .add(toggle(storage, Setting.ENTITY_COLLISION))
                        .add(toggle(storage, Setting.BOUNCE))
                        .add(toggle(storage, Setting.LOW_TRACTION))
                        .add(toggle(storage, Setting.WATER_PHYSICS))
                        .build(),
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "fbp_blocks"))
                        .add(toggle(storage, Setting.SMART_BREAKING))
                        .add(toggle(storage, Setting.PLACE_ANIMATION))
                        .add(toggle(storage, Setting.PLACE_PARTICLES))
                        .build(),
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "fbp_weather"))
                        .add(toggle(storage, Setting.WEATHER))
                        .add(toggle(storage, Setting.DYNAMIC_WEATHER))
                        .add(percent(storage, Setting.WEATHER_DENSITY, 75, 500))
                        .add(percent(storage, Setting.WEATHER_DISTANCE, 75, 250))
                        .build()));
    }

    private static <T> OptionImpl.Builder<FbpOptionsStorage, T> builder(Class<T> type, FbpOptionsStorage storage, Setting setting) {
        String path = setting.name().toLowerCase(Locale.ROOT);
        String key = "celeritas.options.fbp_" + path;
        return OptionImpl.createBuilder(type, storage)
                .setId(new ResourceLocation("fbp", path))
                .setName(ComponentUtil.translatable(key + ".name"))
                .setTooltip(ComponentUtil.translatable(key + ".tooltip"));
    }

    private static Option<Boolean> toggle(FbpOptionsStorage storage, Setting setting) {
        return builder(boolean.class, storage, setting)
                .setControl(TickBoxControl::new)
                .setBinding((data, value) -> data.set(setting, value), data -> (boolean) data.get(setting))
                .build();
    }

    private static Option<Integer> integer(FbpOptionsStorage storage, Setting setting, int min, int max, ControlValueFormatter formatter) {
        return builder(int.class, storage, setting)
                .setControl(option -> new SliderControl(option, min, max, 1, formatter))
                .setBinding((data, value) -> data.set(setting, value), data -> (int) data.get(setting))
                .build();
    }

    private static Option<Integer> percent(FbpOptionsStorage storage, Setting setting, int min, int max) {
        return builder(int.class, storage, setting)
                .setControl(option -> new SliderControl(option, min, max, 1, ControlValueFormatter.percentage()))
                .setBinding((data, value) -> data.set(setting, value / 100.0f),
                        data -> Math.round((float) data.get(setting) * 100))
                .build();
    }
}
