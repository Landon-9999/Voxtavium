/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.gui;

import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.IrisCommon;
import net.irisshaders.iris.shaderpack.ShaderPack;
import net.irisshaders.iris.shaderpack.option.Profile;
import net.irisshaders.iris.shaderpack.option.menu.*;
import net.irisshaders.iris.shaderpack.option.values.MutableOptionValues;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextFormatting;
import org.taumc.celeritas.api.options.control.*;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.structure.*;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.frame.AbstractFrame;
import org.taumc.celeritas.impl.gui.frame.OptionPageFrame;
import org.taumc.celeritas.impl.gui.frame.ScrollableFrame;
import org.taumc.celeritas.impl.gui.frame.tab.TabHeaderWidget;
import org.taumc.celeritas.impl.gui.widgets.AbstractWidget;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.Dim2i;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.Predicate;

public final class ShaderPackSettingsFrame extends AbstractFrame {
    private record SearchRoute(List<String> screens, String title) { }

    static final class State {
        final Map<String, Option<?>> options = new LinkedHashMap<>();
        final List<String> history = new ArrayList<>();
        String screenId = "";
        ShaderPack pack;
        private OptionPage searchPage;
        final Map<OptionGroup, SearchRoute> searchRoutes = new LinkedHashMap<>();
        private final Map<String, String> profileDrafts = new LinkedHashMap<>();
        private ITextComponent profileLabel;

        private void invalidateSearch() {
            this.searchPage = null;
            this.searchRoutes.clear();
            this.profileDrafts.clear();
            this.profileLabel = null;
        }


        void clear() {
            this.options.clear(); this.history.clear(); this.screenId = ""; this.pack = null; this.invalidateSearch();
        }

        void refresh(boolean changedPack) {
            this.options.clear();
            this.invalidateSearch();
            this.pack = IrisCommon.getCurrentPack().orElse(null);
            if (changedPack) { this.history.clear(); this.screenId = ""; }
        }

        void syncPack() {
            ShaderPack loaded = IrisCommon.getCurrentPack().orElse(null);
            if (this.pack != loaded) { this.clear(); this.pack = loaded; }
        }

        OptionPage searchPage(ShaderOptionsMenu menu) {
            this.syncPack();
            if (this.searchPage == null) {
                this.searchRoutes.clear();
                OptionMenuContainer container = this.pack.getMenuContainer();
                ArrayDeque<SearchRoute> pending = new ArrayDeque<>();
                pending.add(new SearchRoute(List.of(""), ShaderOptionsMenu.text("settings").getUnformattedText()));
                Set<String> visited = new HashSet<>();
                visited.add("");
                Set<String> indexed = new HashSet<>();
                ImmutableList.Builder<OptionGroup> groups = ImmutableList.builder();
                while (!pending.isEmpty()) {
                    SearchRoute route = pending.removeFirst();
                    String screenId = route.screens.get(route.screens.size() - 1);
                    OptionMenuElementScreen screen = screenId.isEmpty() ? container.mainScreen : container.subScreens.get(screenId);
                    OptionGroup.Builder group = null;
                    for (OptionMenuElement element : screen.elements) {
                        String key;
                        if (element instanceof OptionMenuBooleanOptionElement bool) key = "option:" + bool.optionId;
                        else if (element instanceof OptionMenuStringOptionElement string) key = "option:" + string.optionId;
                        else if (element instanceof OptionMenuLinkElement link) {
                            if (!container.subScreens.containsKey(link.targetScreenId)) continue;
                            if (visited.add(link.targetScreenId)) {
                                List<String> path = new ArrayList<>(route.screens.size() + 1);
                                for (int i = 0; i < route.screens.size(); i++) path.add(route.screens.get(i));
                                path.add(link.targetScreenId);
                                String title = this.translate("screen." + link.targetScreenId, link.targetScreenId);
                                if (!screenId.isEmpty()) title = route.title + " → " + title;
                                pending.addLast(new SearchRoute(path, title));
                            }
                            key = "screen:" + link.targetScreenId;
                        } else if (element instanceof OptionMenuProfileElement) key = "profile";
                        else continue;
                        if (!indexed.add(key)) continue;
                        Option<?> option = this.option(element, menu);
                        if (option != null) {
                            if (group == null) group = OptionGroup.createBuilder();
                            group.add(option);
                        }
                    }
                    if (group != null) {
                        OptionGroup built = group.build();
                        groups.add(built);
                        this.searchRoutes.put(built, route);
                    }
                }
                this.searchPage = new OptionPage(OptionIdentifier.create("celeritas", "shader_pack_search", Void.class),
                        ShaderOptionsMenu.text("settings"), groups.build());
            }
            return this.searchPage;
        }

        Option<?> option(OptionMenuElement element, ShaderOptionsMenu menu) {
            if (element instanceof OptionMenuBooleanOptionElement bool) {
                return this.options.computeIfAbsent(bool.optionId, id -> OptionImpl.createBuilder(boolean.class, this.packStorage())
                        .setId(this.optionId(menu, "boolean/" + id, boolean.class))
                        .setName(ComponentUtil.literal(this.translate("option." + id, id)))
                        .setTooltip(ComponentUtil.literal(this.translate("option." + id + ".comment", bool.option.getComment().orElse(""))))
                        .setControl(TickBoxControl::new)
                        .setBinding((pack, value) -> IrisCommon.getShaderPackOptionQueue().put(id, Boolean.toString(value)),
                                pack -> IrisCommon.getShaderPackOptionQueue().containsKey(id)
                                        ? Boolean.parseBoolean(IrisCommon.getShaderPackOptionQueue().get(id))
                                        : bool.getAppliedOptionValues().getBooleanValueOrDefault(id))
                        .build());
            } else if (element instanceof OptionMenuStringOptionElement string) {
                List<String> values = string.option.getAllowedValues();
                if (values.isEmpty()) return null;
                return this.options.computeIfAbsent(string.optionId, id -> OptionImpl.createBuilder(int.class, this.packStorage())
                        .setId(this.optionId(menu, "string/" + id, int.class))
                        .setName(ComponentUtil.literal(this.translate("option." + id, id)))
                        .setTooltip(ComponentUtil.literal(this.translate("option." + id + ".comment", string.option.getComment().orElse(""))))
                        .setControl(option -> string.slider && values.size() > 1
                                ? new SliderControl(option, 0, values.size() - 1, 1, index -> this.valueLabel(id, values.get(index)))
                                : new ValueCycleControl(option, values.stream().map(value -> this.valueLabel(id, value)).toList()))
                        .setBinding((pack, value) -> IrisCommon.getShaderPackOptionQueue().put(id, values.get(value)),
                                pack -> Math.max(0, values.indexOf(IrisCommon.getShaderPackOptionQueue().getOrDefault(id,
                                        string.getAppliedOptionValues().getStringValueOrDefault(id)))))
                        .build());
            } else if (element instanceof OptionMenuLinkElement link) {
                return this.actionOption("screen/" + link.targetScreenId, menu,
                        this.translate("screen." + link.targetScreenId, link.targetScreenId), ">",
                        () -> menu.openSettingsScreen(link.targetScreenId));
            } else if (element instanceof OptionMenuProfileElement profile) {
                return this.actionOption("profile", menu, ShaderOptionsMenu.text("profile_label").getUnformattedText(),
                        () -> this.profileLabel(profile), () -> {
                    menu.stageOptionEdits();
                    Profile next = profile.profiles.scan(profile.options, profile.getPendingOptionValues()).next;
                    if (next != null) IrisCommon.queueShaderPackOptionsFromProfile(next);
                    this.options.clear();
                    this.invalidateSearch();
                    menu.rebuild();
                });
            }
            return null;
        }
        private ITextComponent profileLabel(OptionMenuProfileElement profile) {
            boolean changed = this.profileLabel == null;
            var applied = this.pack.getShaderPackOptions().getOptionValues();
            var queued = IrisCommon.getShaderPackOptionQueue();
            for (String id : profile.options.getBooleanOptions().keySet()) {
                Option<?> draft = this.options.get(id);
                String value = draft != null && draft.hasChanged() ? Boolean.toString((Boolean) draft.getValue())
                        : queued.getOrDefault(id, Boolean.toString(applied.getBooleanValueOrDefault(id)));
                changed |= !Objects.equals(this.profileDrafts.put(id, value), value);
            }
            for (var entry : profile.options.getStringOptions().entrySet()) {
                String id = entry.getKey();
                Option<?> draft = this.options.get(id);
                String value = draft != null && draft.hasChanged() ? entry.getValue().getOption().getAllowedValues().get((Integer) draft.getValue())
                        : queued.getOrDefault(id, applied.getStringValueOrDefault(id));
                changed |= !Objects.equals(this.profileDrafts.put(id, value), value);
            }
            if (changed) {
                var current = profile.profiles.scan(profile.options, new MutableOptionValues(profile.options, this.profileDrafts)).current;
                this.profileLabel = current.map(value -> ComponentUtil.literal(this.translate("profile." + value.name, value.name)))
                        .orElseGet(() -> ShaderOptionsMenu.text("profile_custom"));
            }
            return this.profileLabel;
        }


        private OptionStorage<ShaderPack> packStorage() { return () -> this.pack; }

        private <T> OptionIdentifier<T> optionId(ShaderOptionsMenu menu, String key, Class<T> type) {
            return OptionIdentifier.create("shaderpack", menu.selectedPack() + "/" + key, type);
        }

        private Option<Integer> actionOption(String key, ShaderOptionsMenu menu, String name, String value, Runnable action) {
            ITextComponent label = ComponentUtil.literal(value);
            return this.actionOption(key, menu, name, () -> label, action);
        }

        private Option<Integer> actionOption(String key, ShaderOptionsMenu menu, String name, Supplier<ITextComponent> value, Runnable action) {
            return OptionImpl.createBuilder(int.class, this.packStorage()).setId(this.optionId(menu, key, int.class))
                    .setName(ComponentUtil.literal(name))
                    .setTooltip(ComponentUtil.empty())
                    .setBinding((pack, ignored) -> { }, pack -> 0)
                    .setControl(option -> new ValueCycleControl(option, value, action)).build();
        }

        private ITextComponent valueLabel(String id, String value) {
            return ComponentUtil.literal(this.translate("prefix." + id, "") + this.translate("value." + id + "." + value, value)
                    + this.translate("suffix." + id, ""));
        }

        private String translate(String key, String fallback) {
            String language = Minecraft.getMinecraft().gameSettings.language;
            Map<String, String> translations = this.pack.getLanguageMap().getTranslations(language == null ? "en_us" : language.toLowerCase(Locale.ROOT));
            if (translations != null && translations.containsKey(key)) return translations.get(key);
            translations = this.pack.getLanguageMap().getTranslations("en_us");
            return translations == null ? fallback : translations.getOrDefault(key, fallback);
        }
    }

    private final ShaderOptionsMenu menu;
    private final State state;
    private final boolean searching;
    private final Predicate<Option<?>> optionFilter;
    private final Map<OptionGroup, List<String>> headerLines;

    public ShaderPackSettingsFrame(Dim2i dim, ShaderOptionsMenu menu, State state, boolean searching,
                                   Predicate<Option<?>> optionFilter) {
        super(dim, false);
        this.menu = menu;
        this.state = state;
        this.searching = searching;
        this.optionFilter = optionFilter;
        this.headerLines = searching ? new LinkedHashMap<>() : Map.of();
        this.state.syncPack();
        this.buildFrame();
    }

    @Override
    public void buildFrame() {
        this.children.clear(); this.drawable.clear(); this.controlElements.clear();
        if (this.state.pack == null || !this.menu.hasPackSettings()) { super.buildFrame(); return; }
        OptionPage page;
        if (this.searching) {
            page = this.state.searchPage(this.menu);
        } else {
            OptionMenuElementScreen screen = this.state.screenId.isEmpty() ? this.state.pack.getMenuContainer().mainScreen
                    : this.state.pack.getMenuContainer().subScreens.get(this.state.screenId);
            if (screen == null) {
                this.state.screenId = "";
                this.state.history.clear();
                screen = this.state.pack.getMenuContainer().mainScreen;
            }
            OptionGroup.Builder group = OptionGroup.createBuilder();
            for (OptionMenuElement element : screen.elements) {
                Option<?> option = this.state.option(element, this.menu);
                if (option != null) group.add(option);
            }
            page = new OptionPage(OptionIdentifier.create("celeritas", "shader_pack_settings"),
                    ShaderOptionsMenu.text("settings"), ImmutableList.of(group.build()));
        }
        Dim2i viewport = this.dim.withHeight(this.dim.height() - this.menu.footerSpace(this.dim.width()));
        OptionPageFrame optionsFrame = this.searching ? new SearchResultsFrame(viewport, page)
                : OptionPageFrame.createBuilder().setDimension(viewport).setOptionPage(page).setOptionFilter(this.optionFilter).build();
        this.children.add(ScrollableFrame.createBuilder().setDimension(viewport).setFrame(optionsFrame)
                .setScrollBarGap(MenuHeaderLayout.PANE_GAP)
                .setVerticalScrollBarOffset(this.menu.scrollOffset()).build());
        super.buildFrame();
    }

    private final class SearchResultsFrame extends OptionPageFrame {
        SearchResultsFrame(Dim2i dim, OptionPage page) {
            super(dim, false, page, ShaderPackSettingsFrame.this.optionFilter);
        }

        @Override
        protected int getGroupHeaderHeight(OptionGroup group) {
            List<String> lines = headerLines.get(group);
            if (lines == null) {
                lines = this.font.listFormattedStringToWidth(TextFormatting.BOLD + state.searchRoutes.get(group).title,
                        MenuHeaderLayout.sectionTextWidth(this.dim.width(), false));
                headerLines.put(group, lines);
            }
            return Math.max(20, lines.size() * this.font.FONT_HEIGHT + 10);
        }

        @Override
        protected AbstractWidget createGroupHeader(OptionGroup group, Dim2i dim) {
            SearchRoute route = state.searchRoutes.get(group);
            List<String> lines = headerLines.get(group);
            TabHeaderWidget header = new TabHeaderWidget(dim, ComponentUtil.literal(route.title), () -> menu.openSearchRoute(route.screens)) {
                @Override
                protected int getLeftAlignedTextOffset() {
                    return MenuHeaderLayout.sectionTextInset();
                }

                @Override
                protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
                    int top = dim.getCenterY() - lines.size() * this.font.FONT_HEIGHT / 2;
                    for (int i = 0; i < lines.size(); i++) {
                        this.drawString(graphics, lines.get(i), x, top + i * this.font.FONT_HEIGHT, color);
                    }
                }
            };
            header.setLeftAligned(true);
            return header;
        }
    }


    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (!this.menu.hasPackSettings()) return;
        super.render(graphics, mouseX, mouseY, delta);
    }


    static Option<Integer> unavailableFavorite(String key, SodiumGameOptions.ShaderFavorite snapshot) {
        ITextComponent tooltip = ComponentUtil.translatable("celeritas.options.favorites.shader_unavailable.tooltip");
        if (!snapshot.tooltip.isEmpty()) tooltip.appendText("\n\n" + snapshot.tooltip);
        OptionStorage<SodiumGameOptions.ShaderFavorite> storage = () -> snapshot;
        return OptionImpl.createBuilder(int.class, storage)
                .setId(OptionIdentifier.create("celeritas", "unavailable/" + key, int.class))
                .setName(ComponentUtil.literal(snapshot.name))
                .setTooltip(tooltip)
                .setEnabled(false)
                .setBinding((data, value) -> {
                    throw new IllegalStateException("Unavailable shader favorites cannot be edited");
                }, data -> 0)
                .setControl(option -> new ValueCycleControl(option,
                        List.of(ComponentUtil.translatable("celeritas.options.favorites.shader_unavailable"))))
                .build();
    }

    private static final class ValueCycleControl implements Control<Integer> {
        private final Option<Integer> option;
        private final List<ITextComponent> values;
        private final Runnable action;
        private final Supplier<ITextComponent> dynamicValue;
        ValueCycleControl(Option<Integer> option, List<ITextComponent> values) { this(option, values, null); }
        ValueCycleControl(Option<Integer> option, List<ITextComponent> values, Runnable action) {
            this.option = option; this.values = values; this.action = action;
            this.dynamicValue = null;
        }
        ValueCycleControl(Option<Integer> option, Supplier<ITextComponent> value, Runnable action) {
            this.option = option; this.values = List.of(); this.action = action; this.dynamicValue = value;
        }
        private ITextComponent getValueLabel() {
            return this.dynamicValue == null ? this.values.get(this.option.getValue()) : this.dynamicValue.get();
        }
        public Option<Integer> getOption() { return this.option; }
        public int getMaxWidth() { return 100; }
        public ControlElement<Integer> createElement(Dim2i dim) {
            return new ControlElement<>(this.option, dim) {
                private int valueWidth;
                @Override
                public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                    String shown = this.font.trimStringToWidth(getValueLabel().getFormattedText(), Math.max(0, this.dim.width() / 2));
                    this.valueWidth = this.font.getStringWidth(shown);
                    super.render(graphics, mouseX, mouseY, delta);
                    this.drawString(graphics, shown, this.dim.getLimitX() - this.valueWidth - 6, this.dim.getCenterY() - 4,
                            this.option.isAvailable() ? 0xFFFFFFFF : 0xFFAAAAAA);
                }
                @Override
                protected int getControlWidth() {
                    return this.valueWidth + 6;
                }
                private void activate(boolean reverse) {
                    if (action != null) action.run();
                    else this.option.setValue(Math.floorMod(this.option.getValue() + (reverse ? -1 : 1), values.size()));
                    this.playClickSound();
                }
                @Override
                public boolean mouseClicked(double x, double y, int button) {
                    if (this.option.isAvailable() && this.dim.containsCursor(x, y) && (button == 0 || button == 1)) {
                        this.activate(button == 1 || GuiScreen.isShiftKeyDown());
                        return true;
                    }
                    return false;
                }
                @Override
                public boolean keyPressed(int key) {
                    if (this.option.isAvailable() && this.isFocused() && this.keySelected(key)) {
                        this.activate(GuiScreen.isShiftKeyDown());
                        return true;
                    }
                    return false;
                }
            };
        }
    }
}
