/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.gui;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Multimap;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.IrisVintage;
import net.irisshaders.iris.config.IrisConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.text.ITextComponent;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.CeleritasShaderVersionService;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.structure.*;
import org.taumc.celeritas.impl.gui.frame.tab.Tab;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.widgets.AbstractWidget;
import org.taumc.celeritas.impl.util.Dim2i;
import org.taumc.celeritas.impl.util.ComponentUtil;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.List;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class ShaderOptionsMenu {
    public static final String SECTION = "celeritas_shaders";
    private static final ITextComponent SELECT_PACK = text("select_pack");
    private static final ITextComponent ENABLE_SHADERS = text("settings_enable_shaders");
    private static final ITextComponent APPLY_SELECTION = text("settings_apply_selection");
    private static final ITextComponent LOAD_PACK = text("settings_load_pack");
    private static final ITextComponent PACK_MISMATCH = text("settings_pack_mismatch");
    private final CeleritasVideoOptionsScreen owner;
    private final AtomicReference<Integer> scrollOffset;
    private final AtomicReference<Integer> packScrollOffset = new AtomicReference<>(0);
    private final ShaderPackSettingsFrame.State settings = new ShaderPackSettingsFrame.State();
    private final OptionPage globals;
    private final Map<String, Option<?>> unavailableFavorites = new HashMap<>();
    private String selectedPack;
    private boolean shadersEnabled;
    private boolean retryRequested;
    private ITextComponent statusMessage;
    private List<String> statusLines = List.of();
    private int statusWidth;
    private long statusExpiresAt;
    public ShaderOptionsMenu(CeleritasVideoOptionsScreen owner, AtomicReference<Integer> scrollOffset) {
        this.scrollOffset = scrollOffset;
        this.owner = owner;
        this.selectedPack = configuredPack();
        this.shadersEnabled = configuredShadersEnabled();
        this.globals = new OptionPage(OptionIdentifier.create("celeritas", "shader_globals", Void.class),
                text("global_options"), ImmutableList.copyOf(SodiumGameOptionPages.shaderGlobalGroups()));
    }

    public OptionPage globals() { return this.globals; }
    public AtomicReference<Integer> scrollOffset() { return this.scrollOffset; }
    public AtomicReference<Integer> packScrollOffset() { return this.packScrollOffset; }
    public int footerSpace(int paneWidth) { return this.owner.shaderFooterSpace(paneWidth); }

    public void addTabs(Multimap<String, Tab<?>> tabs, boolean searching, Predicate<Option<?>> optionFilter) {
        if (!searching) {
            tabs.put(SECTION, new Tab.Builder<ShaderPackSelectionFrame>().setTitle(text("pack_selection"))
                    .setId(OptionIdentifier.create("celeritas", "shader_pack_selection"))
                    .setFrameFunction(dim -> new ShaderPackSelectionFrame(dim, this)).build());
        } else if (!this.hasPackSettings()
                || this.settings.searchPage(this).getOptions().stream().noneMatch(optionFilter)) {
            return;
        }
        tabs.put(SECTION, new Tab.Builder<ShaderPackSettingsFrame>().setTitle(text("settings"))
                .setId(OptionIdentifier.create("celeritas", "shader_pack_settings"))
                .setAvailable(this::hasPackSettings)
                .setUnavailableReason(this::packSettingsUnavailableReason)
                .setFrameFunction(dim -> new ShaderPackSettingsFrame(dim, this, this.settings, searching, optionFilter)).build());
    }

    public Stream<Option<?>> searchOptions() {
        return this.hasPackSettings() ? this.settings.searchPage(this).getOptions().stream() : Stream.empty();
    }

    public boolean canFavorite(Option<?> option) {
        return !option.getId().getModId().equals("shaderpack")
                || isFavoriteForPack(option.getId().toString(), this.selectedPack);
    }

    static boolean isFavoriteForPack(String key, String pack) {
        if (pack == null) return false;
        String prefix = "shaderpack:" + pack + "/";
        if (!key.startsWith(prefix)) return false;
        String path = key.substring(prefix.length());
        return path.startsWith("boolean/") || path.startsWith("string/") || path.equals("profile");
    }

    public SodiumGameOptions.ShaderFavorite favoriteSnapshot(Option<?> option) {
        return option.getId().getModId().equals("shaderpack") && this.canFavorite(option)
                ? new SodiumGameOptions.ShaderFavorite(option.getName().getUnformattedText(),
                        option.getTooltip().getFormattedText()) : null;
    }

    public Map<String, Option<?>> quickAccessOptions() {
        SodiumGameOptions config = CeleritasVintage.options();
        if (config.favoriteOptions.stream().noneMatch(key -> isFavoriteForPack(key, this.selectedPack))) return Map.of();
        Map<String, Option<?>> favorites = new HashMap<>();
        boolean metadataChanged = false;
        if (this.hasPackSettings()) {
            for (Option<?> option : this.settings.searchPage(this).getOptions()) {
                String key = option.getId().toString();
                if (!isFavoriteForPack(key, this.selectedPack) || !config.favoriteOptions.contains(key)) continue;
                if (!IrisCommon.isFallback()) favorites.put(key, option);
                SodiumGameOptions.ShaderFavorite snapshot = this.favoriteSnapshot(option);
                SodiumGameOptions.ShaderFavorite previous = config.favoriteShaderOptions.get(key);
                if (previous == null || !previous.name.equals(snapshot.name) || !previous.tooltip.equals(snapshot.tooltip)) {
                    config.favoriteShaderOptions.put(key, snapshot);
                    this.unavailableFavorites.remove(key);
                    metadataChanged = true;
                }
            }
        }
        if (metadataChanged && !config.isReadOnly()) {
            try {
                SodiumGameOptions.writeToDisk(config);
            } catch (IOException e) {
                throw new RuntimeException("Couldn't save shader favorite descriptions", e);
            }
        }
        for (String key : config.favoriteOptions) {
            if (favorites.containsKey(key) || !isFavoriteForPack(key, this.selectedPack)) continue;
            favorites.put(key, this.unavailableFavorites.computeIfAbsent(key, id -> {
                SodiumGameOptions.ShaderFavorite snapshot = config.favoriteShaderOptions.get(id);
                if (snapshot == null) {
                    String path = id.substring(("shaderpack:" + this.selectedPack + "/").length());
                    String name = path.equals("profile") ? text("profile_label").getUnformattedText()
                            : path.substring(path.indexOf('/') + 1);
                    snapshot = new SodiumGameOptions.ShaderFavorite(name, "");
                }
                return ShaderPackSettingsFrame.unavailableFavorite(id, snapshot);
            }));
        }
        return favorites;
    }

    public void openSettingsScreen(String screenId) {
        if (!this.hasPackSettings() || !this.settings.pack.getMenuContainer().subScreens.containsKey(screenId)) return;
        this.settings.history.add(this.settings.screenId);
        this.settings.screenId = screenId;
        this.owner.openShaderPackSettings();
    }
    public void openSearchRoute(List<String> screens) {
        if (!this.hasPackSettings() || screens.isEmpty()) return;
        String target = screens.get(screens.size() - 1);
        if (!target.isEmpty() && !this.settings.pack.getMenuContainer().subScreens.containsKey(target)) return;
        this.settings.history.clear();
        for (int i = 0; i < screens.size() - 1; i++) this.settings.history.add(screens.get(i));
        this.settings.screenId = target;
        this.owner.openShaderPackSettings();
    }


    public Stream<Option<?>> options() { return this.settings.options.values().stream(); }
    public String selectedPack() { return this.selectedPack; }
    public boolean shadersEnabled() { return this.shadersEnabled; }
    public boolean packChanged() {
        return !Objects.equals(this.selectedPack, configuredPack())
                || this.shadersEnabled != configuredShadersEnabled();
    }
    public boolean hasChanges() {
        return this.retryRequested || this.packChanged() || !IrisCommon.getShaderPackOptionQueue().isEmpty()
                || this.options().anyMatch(Option::hasChanged);
    }

    public void selectPack(String pack) {
        if (!Objects.equals(pack, this.selectedPack) || !this.shadersEnabled) {
            this.selectedPack = pack;
            this.shadersEnabled = true;
            this.retryRequested = false;
            this.discardPackEdits();
            this.clearStatus();
            this.rebuild();
        } else if (!this.packChanged() && this.hasLoadFailed()) {
            this.retryRequested = true;
            this.clearStatus();
            this.rebuild();
        }
    }

    public void setShadersEnabled(boolean enabled) {
        if (this.shadersEnabled == enabled || enabled && this.selectedPack == null) return;
        this.shadersEnabled = enabled;
        this.retryRequested = false;
        this.discardPackEdits();
        this.clearStatus();
        this.rebuild();
    }

    public boolean hasPackSettings() {
        return this.shadersEnabled && this.selectedPack != null && !this.packChanged()
                && this.selectedPack.equals(IrisCommon.getCurrentPackName())
                && IrisCommon.getCurrentPack().isPresent();
    }
    public ITextComponent packSettingsUnavailableReason() {
        if (this.selectedPack == null) return SELECT_PACK;
        if (!this.shadersEnabled) return ENABLE_SHADERS;
        if (this.packChanged()) return APPLY_SELECTION;
        if (IrisCommon.getCurrentPack().isEmpty()) return LOAD_PACK;
        if (!this.selectedPack.equals(IrisCommon.getCurrentPackName())) return PACK_MISMATCH;
        return null;
    }


    public boolean canGoBack() { return !this.settings.history.isEmpty(); }

    public void goBack() {
        if (!this.canGoBack()) return;
        this.settings.screenId = this.settings.history.remove(this.settings.history.size() - 1);
        this.rebuild();
    }

    public void resetPackOptions() {
        this.discardPackEdits();
        IrisCommon.queueDefaultShaderPackOptionValues();
        this.rebuild();
    }

    public void stageOptionEdits() { this.options().forEach(Option::applyChanges); }

    public void undo() {
        this.selectedPack = configuredPack();
        this.shadersEnabled = configuredShadersEnabled();
        this.retryRequested = false;
        this.discardPackEdits();
        this.clearStatus();
        this.rebuild();
    }

    private void discardPackEdits() {
        IrisCommon.getShaderPackOptionQueue().clear();
        this.settings.clear();
    }

    private boolean hasLoadFailed() {
        return this.shadersEnabled && (IrisCommon.isFallback() || IrisCommon.getCurrentPack().isEmpty()
                || !Objects.equals(this.selectedPack, IrisCommon.getCurrentPackName()));
    }

    public void apply(boolean globalsChanged) {
        if (!globalsChanged && !this.hasChanges()) return;
        this.clearStatus();
        IrisConfig config = IrisCommon.getIrisConfig();
        if (config == null) {
            this.showStatus("configuration_unavailable");
            return;
        }
        boolean changedPack = this.packChanged();
        String oldPack = config.getShaderPackName().orElse(null);
        boolean oldEnabled = config.areShadersEnabled();
        if (changedPack) {
            config.setShaderPackName(this.selectedPack);
            config.setShadersEnabled(this.shadersEnabled);
        }
        try {
            config.save();
        } catch (IOException e) {
            config.setShaderPackName(oldPack);
            config.setShadersEnabled(oldEnabled);
            IRIS_LOGGER.error("Error saving shader configuration file!", e);
            this.showStatus("save_failed");
            return;
        }
        this.retryRequested = false;
        boolean toggleOnly = !globalsChanged && oldEnabled != this.shadersEnabled
                && Objects.equals(oldPack, this.selectedPack)
                && IrisCommon.getShaderPackOptionQueue().isEmpty()
                && !IrisCommon.shouldResetShaderPackOptionsOnNextReload();
        if (toggleOnly) {
            CeleritasShaderVersionService.INSTANCE.reloadAfterToggle();
        } else {
            CeleritasShaderVersionService.INSTANCE.reload();
        }
        if (!this.shadersEnabled) {
            if (Minecraft.getMinecraft().world != null) IrisVintage.resetVanillaGlState();
            else IrisVintage.resetMenuGlState();
        }
        this.settings.refresh(changedPack);
        this.rebuild();
        if (this.hasLoadFailed()) {
            this.showStatus("load_failed");
        }
    }

    public void rebuild() { this.scrollOffset.set(0); this.owner.rebuildUI(); }
    public void showStatus(String key) {
        this.statusMessage = text(key);
        this.statusLines = List.of();
        this.statusWidth = 0;
        this.statusExpiresAt = System.currentTimeMillis() + 6000;
    }

    public void clearStatus() {
        this.statusMessage = null;
        this.statusLines = List.of();
    }

    public void renderStatus(GuiGraphics graphics, Dim2i pane) {
        if (this.statusMessage == null) return;
        if (System.currentTimeMillis() >= this.statusExpiresAt) {
            this.clearStatus();
            return;
        }
        var font = Minecraft.getMinecraft().fontRenderer;
        if (this.statusWidth != pane.width()) {
            this.statusWidth = pane.width();
            this.statusLines = AbstractWidget.split(this.statusMessage.getFormattedText(), Math.max(1, pane.width() - 12));
        }
        int height = this.statusLines.size() * 12 + 8;
        int y = Math.max(pane.y(), pane.getLimitY() - this.footerSpace(pane.width()) - height - 4);
        graphics.fill(pane.x(), y, pane.getLimitX(), y + height, 0xF0000000);
        for (int i = 0; i < this.statusLines.size(); i++) {
            graphics.drawString(font, this.statusLines.get(i), pane.x() + 6, y + 4 + i * 12, 0xFFFFAA00);
        }
    }


    private static String configuredPack() {
        IrisConfig config = IrisCommon.getIrisConfig();
        return config == null ? null : config.getShaderPackName().orElse(null);
    }

    private static boolean configuredShadersEnabled() {
        IrisConfig config = IrisCommon.getIrisConfig();
        return config != null && config.areShadersEnabled();
    }

    public static ITextComponent text(String key, Object... args) {
        return ComponentUtil.translatable("celeritas.shaders." + key, args);
    }
}
