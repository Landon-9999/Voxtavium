/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.gui;

import com.google.common.collect.ImmutableList;
import net.irisshaders.iris.shaderpack.option.Profile;
import net.irisshaders.iris.shaderpack.option.menu.*;
import net.irisshaders.iris.shaderpack.option.values.MutableOptionValues;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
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
import java.util.HashMap;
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
        final String name;
        final Map<String, Option<?>> options = new LinkedHashMap<>();
        final List<String> history = new ArrayList<>();
        String screenId = "";
        final ShaderPackSettingsData pack;
        private OptionPage searchPage;
        final Map<OptionGroup, SearchRoute> searchRoutes = new LinkedHashMap<>();
        private final Map<String, String> profileDrafts = new LinkedHashMap<>();
        private ITextComponent profileLabel;
        private final Map<String, String> savedValues;
        final Map<String, String> changes = new LinkedHashMap<>();

        State(String name, ShaderPackSettingsData pack) {
            this.name = name;
            this.pack = pack;
            this.savedValues = pack.values();
        }

        private void invalidateSearch() {
            this.searchPage = null;
            this.searchRoutes.clear();
            this.profileDrafts.clear();
            this.profileLabel = null;
        }


        String value(String id) {
            return this.changes.getOrDefault(id, this.savedValues.get(id));
        }

        void setDraft(String id, String value) {
            if (Objects.equals(value, this.savedValues.get(id))) this.changes.remove(id);
            else this.changes.put(id, value);
        }

        boolean hasChanges() {
            if (!this.changes.isEmpty()) return true;
            for (Option<?> option : this.options.values()) {
                if (option.hasChanged()) return true;
            }
            return false;
        }

        void stageOptionEdits() {
            this.options.values().forEach(Option::applyChanges);
        }

        void commitSavedChanges() {
            this.savedValues.putAll(this.changes);
            this.changes.clear();
        }

        void undo() {
            this.changes.clear();
            this.options.clear();
            this.invalidateSearch();
        }

        void resetOptions() {
            this.undo();
            this.pack.options().getOptionSet().getBooleanOptions().forEach((id, option) ->
                    this.setDraft(id, Boolean.toString(option.getOption().getDefaultValue())));
            this.pack.options().getOptionSet().getStringOptions().forEach((id, option) ->
                    this.setDraft(id, option.getOption().getDefaultValue()));
        }

        Map<String, String> pendingValues() {
            Map<String, String> values = new HashMap<>(this.savedValues);
            values.putAll(this.changes);
            return values;
        }

        OptionPage searchPage(ShaderOptionsMenu menu) {
            if (this.searchPage == null) {
                this.searchRoutes.clear();
                OptionMenuContainer container = this.pack.menu();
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
                        .setId(this.optionId("boolean/" + id, boolean.class))
                        .setName(ComponentUtil.literal(this.translate("option." + id, id)))
                        .setTooltip(ComponentUtil.literal(this.translate("option." + id + ".comment", bool.option.getComment().orElse(""))))
                        .setControl(TickBoxControl::new)
                        .setBinding((state, value) -> state.setDraft(id, Boolean.toString(value)),
                                state -> Boolean.parseBoolean(state.value(id)))
                        .build());
            } else if (element instanceof OptionMenuStringOptionElement string) {
                List<String> values = string.option.getAllowedValues();
                if (values.isEmpty()) return null;
                return this.options.computeIfAbsent(string.optionId, id -> OptionImpl.createBuilder(int.class, this.packStorage())
                        .setId(this.optionId("string/" + id, int.class))
                        .setName(ComponentUtil.literal(this.translate("option." + id, id)))
                        .setTooltip(ComponentUtil.literal(this.translate("option." + id + ".comment", string.option.getComment().orElse(""))))
                        .setControl(option -> string.slider && values.size() > 1
                                ? new SliderControl(option, 0, values.size() - 1, 1, index -> this.valueLabel(id, values.get(index)))
                                : new ValueCycleControl(option, values.stream().map(value -> this.valueLabel(id, value)).toList()))
                        .setBinding((state, value) -> state.setDraft(id, values.get(value)),
                                state -> Math.max(0, values.indexOf(state.value(id))))
                        .build());
            } else if (element instanceof OptionMenuLinkElement link) {
                return this.actionOption("screen/" + link.targetScreenId,
                        this.translate("screen." + link.targetScreenId, link.targetScreenId), ">",
                        () -> menu.openSettingsScreen(this, link.targetScreenId));
            } else if (element instanceof OptionMenuProfileElement profile) {
                return this.actionOption("profile", ShaderOptionsMenu.text("profile_label").getUnformattedText(),
                        () -> this.profileLabel(profile), () -> {
                    this.stageOptionEdits();
                    Profile next = profile.profiles.scan(profile.options,
                            new MutableOptionValues(profile.options, this.pendingValues())).next;
                    if (next != null) next.optionValues.forEach(this::setDraft);
                    this.options.clear();
                    this.invalidateSearch();
                    menu.rebuild();
                });
            }
            return null;
        }
        private ITextComponent profileLabel(OptionMenuProfileElement profile) {
            boolean changed = this.profileLabel == null;
            for (String id : profile.options.getBooleanOptions().keySet()) {
                Option<?> draft = this.options.get(id);
                String value = draft != null && draft.hasChanged() ? Boolean.toString((Boolean) draft.getValue())
                        : this.value(id);
                changed |= !Objects.equals(this.profileDrafts.put(id, value), value);
            }
            for (var entry : profile.options.getStringOptions().entrySet()) {
                String id = entry.getKey();
                Option<?> draft = this.options.get(id);
                String value = draft != null && draft.hasChanged() ? entry.getValue().getOption().getAllowedValues().get((Integer) draft.getValue())
                        : this.value(id);
                changed |= !Objects.equals(this.profileDrafts.put(id, value), value);
            }
            if (changed) {
                var current = profile.profiles.scan(profile.options, new MutableOptionValues(profile.options, this.profileDrafts)).current;
                this.profileLabel = current.map(value -> ComponentUtil.literal(this.translate("profile." + value.name, value.name)))
                        .orElseGet(() -> ShaderOptionsMenu.text("profile_custom"));
            }
            return this.profileLabel;
        }


        private OptionStorage<State> packStorage() { return () -> this; }

        private <T> OptionIdentifier<T> optionId(String key, Class<T> type) {
            return OptionIdentifier.create("shaderpack", this.name + "/" + key, type);
        }

        private Option<Integer> actionOption(String key, String name, String value, Runnable action) {
            ITextComponent label = ComponentUtil.literal(value);
            return this.actionOption(key, name, () -> label, action);
        }

        private Option<Integer> actionOption(String key, String name, Supplier<ITextComponent> value, Runnable action) {
            return OptionImpl.createBuilder(int.class, this.packStorage()).setId(this.optionId(key, int.class))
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
            Map<String, String> translations = this.pack.language().getTranslations(language == null ? "en_us" : language.toLowerCase(Locale.ROOT));
            if (translations != null && translations.containsKey(key)) return translations.get(key);
            translations = this.pack.language().getTranslations("en_us");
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
        this.buildFrame();
    }

    @Override
    public void buildFrame() {
        this.children.clear(); this.drawable.clear(); this.controlElements.clear();
        if (this.state == null) { super.buildFrame(); return; }
        OptionPage page;
        if (this.searching) {
            page = this.state.searchPage(this.menu);
        } else {
            OptionMenuElementScreen screen = this.state.screenId.isEmpty() ? this.state.pack.menu().mainScreen
                    : this.state.pack.menu().subScreens.get(this.state.screenId);
            if (screen == null) {
                this.state.screenId = "";
                this.state.history.clear();
                screen = this.state.pack.menu().mainScreen;
            }
            OptionGroup.Builder group = OptionGroup.createBuilder();
            for (OptionMenuElement element : screen.elements) {
                Option<?> option = this.state.option(element, this.menu);
                if (option != null) group.add(option);
            }
            page = new OptionPage(OptionIdentifier.create("celeritas", "shader_pack_settings"),
                    ShaderOptionsMenu.text("settings"), ImmutableList.of(group.build()));
        }
        int footerSpace = this.menu.footerSpace(this.dim.width());
        int headerHeight = Math.min(ShaderOptionsMenu.SETTINGS_HEADER_HEIGHT,
                Math.max(0, this.dim.height() - footerSpace - 22));
        this.children.add(this.menu.createStateHeader(
                new Dim2i(this.dim.x(), this.dim.y(), this.dim.width(), headerHeight), this.state));
        int optionsTop = headerHeight > 0 ? headerHeight + 4 : 0;
        Dim2i viewport = new Dim2i(this.dim.x(), this.dim.y() + optionsTop, this.dim.width(),
                Math.max(18, this.dim.height() - optionsTop - footerSpace));
        OptionPageFrame optionsFrame = this.searching ? new SearchResultsFrame(viewport, page)
                : OptionPageFrame.createBuilder().setDimension(viewport).setOptionPage(page).setOptionFilter(this.optionFilter).build();
        this.children.add(ScrollableFrame.createBuilder().setDimension(viewport).setFrame(optionsFrame)
                .setScrollBarGap(MenuHeaderLayout.PANE_GAP)
                .setVerticalScrollBarOffset(this.menu.scrollOffset()).build());
        super.buildFrame();
    }

    private final class SearchResultsFrame extends OptionPageFrame {
        private final ITextComponent sourceTooltip = ShaderOptionsMenu.text("from_shader", ShaderPackNames.displayName(state.name))
                .setStyle(new Style().setColor(TextFormatting.GRAY));

        SearchResultsFrame(Dim2i dim, OptionPage page) {
            super(dim, false, page, ShaderPackSettingsFrame.this.optionFilter);
        }

        @Override
        protected ITextComponent getSearchSourceTooltip(Option<?> option) {
            return "shaderpack".equals(option.getId().getModId()) ? this.sourceTooltip : super.getSearchSourceTooltip(option);
        }

        @Override
        protected int getGroupHeaderHeight(OptionGroup group) {
            List<String> lines = headerLines.get(group);
            if (lines == null) {
                lines = split(TextFormatting.BOLD + state.searchRoutes.get(group).title,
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
        if (this.state == null) return;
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
