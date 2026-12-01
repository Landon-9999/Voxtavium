/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.gui;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.Multimap;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.IrisVintage;
import net.irisshaders.iris.config.IrisConfig;
import net.irisshaders.iris.helpers.StringPair;
import net.minecraft.client.Minecraft;
import net.minecraft.util.text.ITextComponent;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.CeleritasShaderVersionService;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.structure.*;
import org.taumc.celeritas.impl.gui.frame.tab.Tab;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.theme.DefaultColors;
import org.taumc.celeritas.impl.gui.widgets.AbstractWidget;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.util.Dim2i;
import org.taumc.celeritas.impl.util.ComponentUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.List;

import static net.irisshaders.iris.IrisLogging.IRIS_LOGGER;

public final class ShaderOptionsMenu {
    public static final String SECTION = "celeritas_shaders";
    static final int STATE_HEADER_HEIGHT = 32;
    static final int SETTINGS_HEADER_HEIGHT = 46;
    private static final ITextComponent CHOOSE_PACK = text("choose_pack_settings");
    private static final ITextComponent REQUIRES_ACTIVE = text("sidebar_requires_active");
    private final CeleritasVideoOptionsScreen owner;
    private final AtomicReference<Integer> scrollOffset;
    private final AtomicReference<Integer> packScrollOffset = new AtomicReference<>(0);
    private final Map<String, ShaderPackSettingsFrame.State> settings = new LinkedHashMap<>();
    private ShaderPackSettingsFrame.State viewedSettings;
    private ImmutableList<StringPair> environmentDefines;
    private final OptionPage globals;
    private final Map<String, Option<?>> unavailableFavorites = new HashMap<>();
    private String selectedPack;
    private boolean shadersEnabled;
    private boolean retryRequested;
    private boolean rendererReloadPending;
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
        this.cacheLoadedSettings();
        this.viewedSettings = this.settings.get(this.selectedPack);
        if (this.hasLoadFailed()) this.showLoadFailure();
    }

    public OptionPage globals() { return this.globals; }
    public AtomicReference<Integer> scrollOffset() { return this.scrollOffset; }
    public AtomicReference<Integer> packScrollOffset() { return this.packScrollOffset; }
    public int footerSpace(int paneWidth) { return this.owner.shaderFooterSpace(paneWidth); }

    public void addTabs(Multimap<String, Tab<?>> tabs, boolean searching, Predicate<Option<?>> optionFilter) {
        if (!searching) {
            tabs.put(SECTION, new Tab.Builder<ShaderPackSelectionFrame>().setTitle(text("pack_selection"))
                    .setId(OptionIdentifier.create("celeritas", "shader_pack_selection"))
                    .setFrameFunction(dim -> new ShaderPackSelectionFrame(dim, this, this.owner::openExternalLink)).build());
        } else if (!this.hasPackSettings()
                || this.viewedSettings.searchPage(this).getOptions().stream().noneMatch(optionFilter)) {
            return;
        }
        tabs.put(SECTION, new Tab.Builder<ShaderPackSettingsFrame>().setTitle(text("settings"))
                .setId(OptionIdentifier.create("celeritas", "shader_pack_settings"))
                .setAvailable(this::hasPackSettings)
                .setSelectable(this::shadersActive)
                .setUnavailableReason(this::packSettingsUnavailableReason)
                .setFrameFunction(dim -> new ShaderPackSettingsFrame(dim, this, this.viewedSettings, searching, optionFilter)).build());
    }

    public Stream<Option<?>> searchOptions() {
        return this.hasPackSettings() ? this.viewedSettings.searchPage(this).getOptions().stream() : Stream.empty();
    }

    public boolean canFavorite(Option<?> option) {
        if (!option.getId().getModId().equals("shaderpack")) return true;
        for (String pack : this.settings.keySet()) {
            if (isFavoriteForPack(option.getId().toString(), pack)) return true;
        }
        return false;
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
        boolean live = this.shadersEnabled && !this.packChanged() && this.selectedPack != null
                && this.selectedPack.equals(IrisCommon.getCurrentPackName()) && IrisCommon.getCurrentPack().isPresent()
                && !IrisCommon.isFallback();
        ShaderPackSettingsFrame.State selectedSettings = this.settings.get(this.selectedPack);
        if (live && selectedSettings == null) {
            this.cacheLoadedSettings();
            selectedSettings = this.settings.get(this.selectedPack);
        }
        if (selectedSettings != null) {
            for (Option<?> option : selectedSettings.searchPage(this).getOptions()) {
                String key = option.getId().toString();
                if (!isFavoriteForPack(key, this.selectedPack) || !config.favoriteOptions.contains(key)) continue;
                if (live) favorites.put(key, option);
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

    public FlatButtonWidget createQuickAccessToggle(Dim2i dim) {
        String action = this.pendingAction();
        int activeColor = Objects.equals(this.selectedPack, this.loadedPackName())
                ? DefaultColors.ELEMENT_ACTIVATED : 0xFFFFFFFF;
        FlatButtonWidget button = new FlatButtonWidget(dim, text("enable_shaders"),
                () -> this.setShadersEnabled(!this.shadersEnabled)) {
            private final int captionWidth = Math.max(0, dim.width() - 36);
            private final String caption = this.font.trimStringToWidth(this.getLabel().getFormattedText(), this.captionWidth);
            private final String pendingCaption = this.font.trimStringToWidth(
                    text("pending_action", action).getFormattedText(), this.captionWidth);
            private final String combinedCaption = this.font.trimStringToWidth(
                    text("pending_both", action).getFormattedText(), this.captionWidth);

            @Override
            protected int getLeftAlignedTextOffset() {
                return 6;
            }

            @Override
            protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
                if (this.dim.height() < this.font.FONT_HEIGHT) return;
                boolean pending = ShaderOptionsMenu.this.selectionPending();
                boolean checked = ShaderOptionsMenu.this.shadersEnabled;
                String shown = pending ? ShaderOptionsMenu.this.settingsPending()
                        ? this.combinedCaption : this.pendingCaption : this.caption;
                this.drawString(graphics, shown, x, y, pending ? 0xFFFFAA00 : color);
                if (this.dim.width() >= CHECKBOX_SIZE + 12) {
                    this.drawCheckbox(graphics, this.dim.getLimitX() - 16,
                            this.dim.getCenterY() - CHECKBOX_SIZE / 2, checked,
                            pending ? 0xFFFFAA00 : checked ? activeColor : 0xFFFFFFFF);
                }
            }
        };
        button.setLeftAligned(true);
        return button;
    }

    void openSettingsScreen(ShaderPackSettingsFrame.State settings, String screenId) {
        if (!settings.pack.menu().subScreens.containsKey(screenId)) return;
        this.viewedSettings = settings;
        settings.history.add(settings.screenId);
        settings.screenId = screenId;
        this.owner.openShaderPackSettings();
    }
    public void openSearchRoute(List<String> screens) {
        if (!this.hasPackSettings() || screens.isEmpty()) return;
        String target = screens.get(screens.size() - 1);
        if (!target.isEmpty() && !this.viewedSettings.pack.menu().subScreens.containsKey(target)) return;
        this.viewedSettings.history.clear();
        for (int i = 0; i < screens.size() - 1; i++) this.viewedSettings.history.add(screens.get(i));
        this.viewedSettings.screenId = target;
        this.owner.openShaderPackSettings();
    }

    void openPackSettings(String pack) {
        if (pack == null) return;
        try {
            ShaderPackSettingsFrame.State settings = this.settingsFor(pack);
            settings.screenId = "";
            settings.history.clear();
            this.viewedSettings = settings;
            this.clearStatus();
            this.owner.openShaderPackSettings();
        } catch (IOException | RuntimeException e) {
            IRIS_LOGGER.error("Failed to read settings for shader pack {}", pack, e);
            this.showStatus("settings_load_failed");
        }
    }

    private void cacheLoadedSettings() {
        var pack = IrisCommon.getCurrentPack().orElse(null);
        String name = IrisCommon.getCurrentPackName();
        if (pack == null || name == null) return;
        ShaderPackSettingsFrame.State state = new ShaderPackSettingsFrame.State(name, ShaderPackSettingsData.from(pack));
        this.settings.put(name, state);
        this.adoptSharedQueue(state);
    }

    private ShaderPackSettingsFrame.State settingsFor(String name) throws IOException {
        ShaderPackSettingsFrame.State state = this.settings.get(name);
        if (state == null) {
            var loaded = IrisCommon.getCurrentPack().orElse(null);
            ShaderPackSettingsData data;
            if (loaded != null && name.equals(IrisCommon.getCurrentPackName())) {
                data = ShaderPackSettingsData.from(loaded);
            } else {
                if (this.environmentDefines == null) this.environmentDefines = ShaderPackSettingsData.environmentDefines();
                data = ShaderPackSettingsData.load(name, this.environmentDefines);
            }
            state = new ShaderPackSettingsFrame.State(name, data);
            this.settings.put(name, state);
        }
        this.adoptSharedQueue(state);
        return state;
    }

    private void adoptSharedQueue(ShaderPackSettingsFrame.State state) {
        if (!Objects.equals(state.name, configuredPack())) return;
        IrisCommon.getShaderPackOptionQueue().forEach(state::setDraft);
        IrisCommon.clearShaderPackOptionQueue();
    }


    public Stream<Option<?>> options() {
        return this.settings.values().stream().flatMap(state -> state.options.values().stream());
    }
    public String selectedPack() { return this.selectedPack; }
    public boolean shadersEnabled() { return this.shadersEnabled; }
    public boolean packChanged() {
        return !Objects.equals(this.selectedPack, configuredPack())
                || this.shadersEnabled != configuredShadersEnabled();
    }
    boolean selectionPending() { return this.rendererReloadPending || this.retryRequested || this.packChanged(); }
    boolean settingsPending() {
        if (!IrisCommon.getShaderPackOptionQueue().isEmpty()) return true;
        for (ShaderPackSettingsFrame.State state : this.settings.values()) {
            if (state.hasChanges()) return true;
        }
        for (Option<?> option : this.globals.getOptions()) {
            if (option.hasChanged()) return true;
        }
        return false;
    }
    boolean hasUndoableChanges() {
        return this.retryRequested || this.packChanged() || this.settingsPending();
    }

    boolean hasPendingRendererReload() {
        return this.rendererReloadPending;
    }


    public boolean hasChanges() {
        return this.rendererReloadPending || this.hasUndoableChanges();
    }

    String loadedPackName() {
        return configuredShadersEnabled() && !this.hasLoadFailed() ? IrisCommon.getCurrentPackName() : null;
    }

    boolean shadersActive() {
        return this.loadedPackName() != null;
    }


    boolean packSettingsPending(String pack) {
        ShaderPackSettingsFrame.State state = this.settings.get(pack);
        return state != null && state.hasChanges();
    }

    boolean packPending(String pack) {
        return Objects.equals(pack, this.selectedPack) && this.selectionPending() || this.packSettingsPending(pack);
    }

    private String pendingAction() {
        boolean configuredEnabled = configuredShadersEnabled();
        String key = !this.shadersEnabled && configuredEnabled ? "pending_disable"
                : this.shadersEnabled && !configuredEnabled ? "pending_enable"
                : !Objects.equals(this.selectedPack, configuredPack()) ? "pending_switch" : "pending_reload";
        return text(key).getUnformattedText();
    }

    AbstractWidget createStateHeader(Dim2i dim, ShaderPackSettingsFrame.State editing) {
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean failed = this.hasLoadFailed();
        String loaded = this.loadedPackName();
        String current = failed
                ? text("current_failed", configuredPack() == null ? text("unknown").getUnformattedText()
                        : ShaderPackNames.displayName(configuredPack())).getUnformattedText()
                : loaded == null ? text("current_off").getUnformattedText()
                : text("current", ShaderPackNames.displayName(loaded)).getUnformattedText();
        int width = Math.max(0, dim.width() - 12);
        String currentCaption = font.trimStringToWidth(current, width);
        String editingCaption = editing == null ? null : font.trimStringToWidth(
                text("editing_pack", ShaderPackNames.displayName(editing.name)).getUnformattedText(), width);
        String action = this.pendingAction();
        String shaderCaption = font.trimStringToWidth(text("pending_action", action).getUnformattedText(), width);
        String combinedCaption = font.trimStringToWidth(text("pending_both", action).getUnformattedText(), width);
        String settingsCaption = font.trimStringToWidth(text("pending_action",
                text("settings_pending").getUnformattedText()).getUnformattedText(), width);
        String otherCaption = font.trimStringToWidth(text("pending_action",
                text("other_settings_pending").getUnformattedText()).getUnformattedText(), width);
        String appliedCaption = font.trimStringToWidth(text("no_pending_changes").getUnformattedText(), width);
        return new AbstractWidget() {
            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                if (dim.height() < this.font.FONT_HEIGHT) return;
                boolean selectionPending = ShaderOptionsMenu.this.selectionPending();
                boolean ownPending = editing != null && editing.hasChanges();
                boolean settingsPending = ownPending || ShaderOptionsMenu.this.settingsPending();
                boolean pending = selectionPending || settingsPending;
                String detail = selectionPending ? settingsPending ? combinedCaption : shaderCaption
                        : settingsPending ? editing != null && !ownPending ? otherCaption : settingsCaption : appliedCaption;
                this.drawRect(graphics, dim.x(), dim.y(), dim.getLimitX(), dim.getLimitY(), 0x90000000);
                int rows = Math.max(1, 1 + (dim.height() - this.font.FONT_HEIGHT - 4) / 14);
                int y = dim.y() + 4;
                if (editing != null && rows >= 3) {
                    this.drawString(graphics, editingCaption, dim.x() + 6, y, 0xFFFFFFFF);
                    this.drawString(graphics, currentCaption, dim.x() + 6, y + 14,
                            failed ? 0xFFFF5555 : 0xFFAAAAAA);
                    y += 28;
                } else if (rows >= 2) {
                    this.drawString(graphics, editingCaption == null ? currentCaption : editingCaption,
                            dim.x() + 6, y, editingCaption == null && failed ? 0xFFFF5555 : 0xFFFFFFFF);
                    y += 14;
                } else {
                    y = dim.getCenterY() - this.font.FONT_HEIGHT / 2;
                }
                this.drawString(graphics, detail, dim.x() + 6, y, pending ? 0xFFFFAA00 : 0xFFAAAAAA);
            }
        };
    }

    public void selectPack(String pack) {
        if (!Objects.equals(pack, this.selectedPack) || !this.shadersEnabled) {
            this.selectedPack = pack;
            this.shadersEnabled = true;
            this.retryRequested = false;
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
        this.clearStatus();
        this.rebuild();
    }

    public boolean hasPackSettings() {
        return this.viewedSettings != null;
    }
    public ITextComponent packSettingsUnavailableReason() {
        return !this.shadersActive() ? REQUIRES_ACTIVE : this.hasPackSettings() ? null : CHOOSE_PACK;
    }



    public void goBack() {
        if (this.viewedSettings == null) return;
        if (this.viewedSettings.history.isEmpty()) {
            this.owner.openShaderPackSelection();
            return;
        }
        this.viewedSettings.screenId = this.viewedSettings.history.remove(this.viewedSettings.history.size() - 1);
        this.rebuild();
    }

    public void resetPackOptions() {
        if (this.viewedSettings == null) return;
        this.viewedSettings.resetOptions();
        this.clearStatus();
        this.rebuild();
    }


    public void undo() {
        this.selectedPack = configuredPack();
        this.shadersEnabled = configuredShadersEnabled();
        this.retryRequested = false;
        IrisCommon.clearShaderPackOptionQueue();
        this.settings.values().forEach(ShaderPackSettingsFrame.State::undo);
        this.clearStatus();
        this.rebuild();
    }


    boolean hasLoadFailed() {
        return configuredShadersEnabled() && (IrisCommon.isFallback() || IrisCommon.getCurrentPack().isEmpty()
                || !Objects.equals(configuredPack(), IrisCommon.getCurrentPackName()));
    }

    public void apply(boolean globalsChanged) {
        if (!globalsChanged && !this.hasChanges()) return;
        this.clearStatus();
        this.rendererReloadPending |= globalsChanged;
        if (!IrisCommon.getShaderPackOptionQueue().isEmpty()) {
            String queuedPack = configuredPack();
            if (queuedPack == null) {
                this.showStatus("configuration_unavailable");
                return;
            }
            try {
                this.settingsFor(queuedPack);
            } catch (IOException | RuntimeException e) {
                IRIS_LOGGER.error("Failed to read settings for shader pack {}", queuedPack, e);
                this.showStatus("settings_load_failed");
                return;
            }
        }
        this.settings.values().forEach(ShaderPackSettingsFrame.State::stageOptionEdits);
        boolean changedPack = this.packChanged();
        boolean selectedSettingsChanged = this.packSettingsPending(this.selectedPack);
        boolean reload = this.rendererReloadPending || this.retryRequested || changedPack
                || this.shadersEnabled && selectedSettingsChanged;
        IrisConfig config = IrisCommon.getIrisConfig();
        if ((changedPack || reload) && config == null) {
            this.showStatus("configuration_unavailable");
            return;
        }
        String oldPack = config == null ? null : config.getShaderPackName().orElse(null);
        boolean oldEnabled = config != null && config.areShadersEnabled();
        try {
            for (ShaderPackSettingsFrame.State state : this.settings.values()) {
                if (state.changes.isEmpty()) continue;
                ShaderPackSettingsData.save(state.name, state.changes);
                state.commitSavedChanges();
                if (oldEnabled && Objects.equals(oldPack, state.name)) this.rendererReloadPending = true;
            }
            if (changedPack) {
                config.setShaderPackName(this.selectedPack);
                config.setShadersEnabled(this.shadersEnabled);
                try {
                    config.save();
                } catch (IOException e) {
                    config.setShaderPackName(oldPack);
                    config.setShadersEnabled(oldEnabled);
                    throw e;
                }
            }
        } catch (IOException | RuntimeException e) {
            IRIS_LOGGER.error("Failed to save shader configuration or pack settings", e);
            this.showStatus("save_failed");
            this.rebuild();
            return;
        }
        this.retryRequested = false;
        if (reload) {
            boolean toggleOnly = !this.rendererReloadPending && oldEnabled != this.shadersEnabled
                    && Objects.equals(oldPack, this.selectedPack) && !selectedSettingsChanged
                    && !IrisCommon.shouldResetShaderPackOptionsOnNextReload();
            if (toggleOnly) CeleritasShaderVersionService.INSTANCE.reloadAfterToggle();
            else CeleritasShaderVersionService.INSTANCE.reload();
            if (!this.shadersEnabled) {
                if (Minecraft.getMinecraft().world != null) IrisVintage.resetVanillaGlState();
                else IrisVintage.resetMenuGlState();
            }
            this.rendererReloadPending = false;
        }
        this.refreshSettings();
        this.rebuild();
        if (reload && this.hasLoadFailed()) this.showLoadFailure();
    }

    private void refreshSettings() {
        String viewedPack = this.viewedSettings == null ? null : this.viewedSettings.name;
        String screen = this.viewedSettings == null ? "" : this.viewedSettings.screenId;
        List<String> history = this.viewedSettings == null ? List.of() : new ArrayList<>(this.viewedSettings.history);
        this.settings.clear();
        this.environmentDefines = null;
        this.viewedSettings = null;
        this.cacheLoadedSettings();
        if (viewedPack == null) {
            this.viewedSettings = this.settings.get(this.selectedPack);
            return;
        }
        try {
            this.viewedSettings = this.settingsFor(viewedPack);
            if (screen.isEmpty() || this.viewedSettings.pack.menu().subScreens.containsKey(screen)) {
                this.viewedSettings.screenId = screen;
                this.viewedSettings.history.addAll(history);
            }
        } catch (IOException | RuntimeException e) {
            IRIS_LOGGER.error("Failed to refresh settings for shader pack {}", viewedPack, e);
            this.showStatus("settings_load_failed");
        }
    }

    public void rebuild() { this.scrollOffset.set(0); this.owner.rebuildUI(); }
    private void showLoadFailure() {
        this.showStatus("load_failed");
        String missing = IrisVintage.getMissingShaderFeatures();
        if (missing != null) {
            this.statusMessage.appendText("\n" + missing);
            this.statusExpiresAt = Long.MAX_VALUE;
        }
    }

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
