/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.gui;

import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextFormatting;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.api.options.structure.StandardOptions;
import org.taumc.celeritas.impl.util.ComponentUtil;

public final class OptionWarnings {
    private static final ITextComponent RENDER_DISTANCE = text("render_distance");
    private static final ITextComponent CHUNK_UPDATE_THREADS = text("chunk_update_threads");
    private static final ITextComponent CPU_RENDER_AHEAD = text("cpu_render_ahead_limit");

    private OptionWarnings() {
    }

    public static @Nullable ITextComponent getWarning(Option<?> option) {
        OptionIdentifier<?> id = option.getId();
        if (id == null || !option.isAvailable()) return null;
        if (id.matches(StandardOptions.Option.RENDER_DISTANCE)) {
            return (Integer) option.getValue() > 12 ? RENDER_DISTANCE : null;
        }
        if (id.matches(StandardOptions.Option.CHUNK_UPDATE_THREADS)) {
            return (Integer) option.getValue() != SodiumGameOptions.Defaults.CHUNK_BUILDER_THREADS
                    ? CHUNK_UPDATE_THREADS : null;
        }
        if (id.matches(StandardOptions.Option.CPU_FRAMES_AHEAD)) {
            return (Integer) option.getValue() != SodiumGameOptions.Defaults.CPU_RENDER_AHEAD_LIMIT
                    ? CPU_RENDER_AHEAD : null;
        }
        return null;
    }

    private static ITextComponent text(String option) {
        ITextComponent text = ComponentUtil.translatable("celeritas.options." + option + ".warning");
        text.getStyle().setColor(TextFormatting.GOLD);
        return text;
    }
}
