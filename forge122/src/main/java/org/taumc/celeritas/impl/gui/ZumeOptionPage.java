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
import org.taumc.celeritas.impl.compat.zume.ZumeOptionsStorage;
import org.taumc.celeritas.impl.compat.zume.ZumeOptionsStorage.Setting;
import org.taumc.celeritas.impl.util.ComponentUtil;

import java.util.Locale;

public final class ZumeOptionPage {
    private ZumeOptionPage() {
    }

    @Nullable
    public static OptionPage create() {
        ZumeOptionsStorage storage = ZumeOptionsStorage.create();
        if (storage == null) {
            return null;
        }

        return new OptionPage(OptionIdentifier.create("zume", "settings"),
                ComponentUtil.translatable("celeritas.options.addons.zume.name"), ImmutableList.of(
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "zume_behavior"))
                        .add(toggle(storage, Setting.FIRST_PERSON_TOGGLE))
                        .add(toggle(storage, Setting.SCROLL_ZOOM))
                        .add(decimal(storage, Setting.DEFAULT_ZOOM, 0, 100, 100, ControlValueFormatter.percentage()))
                        .add(integer(storage, Setting.ZOOM_SPEED, 1, 100, 1, ControlValueFormatter.number()))
                        .build(),
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "zume_camera"))
                        .add(toggle(storage, Setting.CINEMATIC_ZOOM))
                        .add(integer(storage, Setting.SMOOTHNESS, 0, 1000, 10,
                                value -> value == 0 ? ComponentUtil.translatable("options.off")
                                        : ComponentUtil.translatable("celeritas.options.zume.milliseconds", value)))
                        .add(decimal(storage, Setting.SENSITIVITY_FLOOR, 0, 100, 100, ControlValueFormatter.percentage()))
                        .build(),
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "zume_third_person"))
                        .add(toggle(storage, Setting.THIRD_PERSON_TOGGLE))
                        .add(decimal(storage, Setting.MINIMUM_DISTANCE, 1, 40, 10,
                                value -> ComponentUtil.translatable("celeritas.options.zume.blocks", tenths(value))))
                        .add(maximumDistance(storage))
                        .build(),
                OptionGroup.createBuilder().setId(new ResourceLocation("celeritas", "zume_advanced"))
                        .add(decimal(storage, Setting.MINIMUM_FOV, 1, 900, 10,
                                value -> ComponentUtil.translatable("celeritas.options.zume.degrees", tenths(value))))
                        .add(decimal(storage, Setting.ANIMATION_EASING, 10, 100, 10,
                                value -> ComponentUtil.literal(tenths(value))))
                        .add(decimal(storage, Setting.ZOOM_EASING, 10, 100, 10,
                                value -> ComponentUtil.literal(tenths(value))))
                        .build()));
    }

    private static <T> OptionImpl.Builder<ZumeOptionsStorage, T> builder(Class<T> type,
            ZumeOptionsStorage storage, Setting setting) {
        String path = setting.name().toLowerCase(Locale.ROOT);
        String translationKey = "celeritas.options.zume_" + path;
        return OptionImpl.createBuilder(type, storage)
                .setId(new ResourceLocation("zume", path))
                .setName(ComponentUtil.translatable(translationKey + ".name"))
                .setTooltip(ComponentUtil.translatable(translationKey + ".tooltip"));
    }

    private static Option<Integer> maximumDistance(ZumeOptionsStorage storage) {
        return builder(int.class, storage, Setting.MAXIMUM_DISTANCE)
                .setControl(option -> new SliderControl(option, 0, 600, 1,
                        value -> value == 0 ? ComponentUtil.translatable("options.off")
                                : ComponentUtil.translatable("celeritas.options.zume.blocks", tenths(value + 40))))
                .setBinding((data, value) -> data.set(Setting.MAXIMUM_DISTANCE, value == 0 ? 0.0 : (value + 40) / 10.0),
                        data -> {
                            double distance = data.getDouble(Setting.MAXIMUM_DISTANCE);
                            return distance == 0.0 ? 0 : Math.max(1, (int) Math.round(distance * 10) - 40);
                        })
                .build();
    }

    private static Option<Boolean> toggle(ZumeOptionsStorage storage, Setting setting) {
        return builder(boolean.class, storage, setting)
                .setControl(TickBoxControl::new)
                .setBinding((data, value) -> data.set(setting, value), data -> data.getBoolean(setting))
                .build();
    }

    private static Option<Integer> integer(ZumeOptionsStorage storage, Setting setting,
            int min, int max, int step, ControlValueFormatter formatter) {
        return builder(int.class, storage, setting)
                .setControl(option -> new SliderControl(option, min, max, step, formatter))
                .setBinding((data, value) -> data.set(setting, (short) value.intValue()), data -> data.getShort(setting))
                .build();
    }

    private static Option<Integer> decimal(ZumeOptionsStorage storage, Setting setting,
            int min, int max, int scale, ControlValueFormatter formatter) {
        return builder(int.class, storage, setting)
                .setControl(option -> new SliderControl(option, min, max, 1, formatter))
                .setBinding((data, value) -> data.set(setting, value / (double) scale),
                        data -> (int) Math.round(data.getDouble(setting) * scale))
                .build();
    }

    private static String tenths(int value) {
        return value / 10 + "." + value % 10;
    }
}
