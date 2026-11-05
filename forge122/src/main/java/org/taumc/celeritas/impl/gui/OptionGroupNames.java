package org.taumc.celeritas.impl.gui;

import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.ITextComponent;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.impl.util.ComponentUtil;

public final class OptionGroupNames {
    private OptionGroupNames() {
    }

    public static ITextComponent title(OptionGroup group) {
        String key = "celeritas.options.groups." + group.getId().getModId() + "." + group.getId().getPath();
        if (I18n.hasKey(key)) return ComponentUtil.translatable(key);
        if (group.getId().equals(OptionGroup.DEFAULT_ID)) {
            return ComponentUtil.translatable("celeritas.options.groups.additional");
        }
        String path = group.getId().getPath().replace('_', ' ').replace('/', ' ');
        return ComponentUtil.literal(path.isEmpty() ? group.getId().getModId()
                : Character.toUpperCase(path.charAt(0)) + path.substring(1));
    }

    @Nullable
    public static ITextComponent tooltip(OptionGroup group) {
        String key = "celeritas.options.groups." + group.getId().getModId() + "." + group.getId().getPath() + ".tooltip";
        return I18n.hasKey(key) ? ComponentUtil.translatable(key) : null;
    }
}
