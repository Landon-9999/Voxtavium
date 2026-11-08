package org.taumc.celeritas.impl.gui;

import com.google.common.collect.ImmutableList;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiVideoSettings;
import net.minecraft.client.gui.GuiConfirmOpenLink;
import net.minecraft.util.text.ITextComponent;
import org.lwjgl.input.Keyboard;
import org.lwjglx.input.Mouse;
import org.lwjglx.Sys;
import org.taumc.celeritas.CeleritasVintage;
import org.embeddedt.embeddium.impl.render.ShaderModBridge;
import org.taumc.celeritas.api.OptionGUIConstructionEvent;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.control.ControlElement;
import org.taumc.celeritas.api.options.control.SliderControl;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.api.options.structure.OptionFlag;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.api.options.structure.OptionStorage;
import org.taumc.celeritas.impl.benchmark.BenchmarkRecorder;
import org.taumc.celeritas.impl.gui.compat.Element;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.frame.AbstractFrame;
import org.taumc.celeritas.impl.gui.frame.BasicFrame;
import org.taumc.celeritas.impl.gui.frame.AddonCatalogFrame;
import org.taumc.celeritas.impl.gui.frame.OptionPageFrame;
import org.taumc.celeritas.impl.gui.frame.ScrollableFrame;
import org.taumc.celeritas.impl.gui.frame.QuickAccessFrame;
import org.taumc.celeritas.impl.gui.frame.components.SearchTextFieldComponent;
import org.taumc.celeritas.impl.gui.frame.components.SearchTextFieldModel;
import org.taumc.celeritas.impl.gui.frame.tab.Tab;
import org.taumc.celeritas.impl.gui.frame.tab.TabFrame;
import org.taumc.celeritas.impl.gui.theme.DefaultColors;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.gui.widgets.AbstractWidget;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.Dim2i;

public class CeleritasVideoOptionsScreen extends GuiScreen {
    private static final OptionIdentifier<Void> QUICK_ACCESS = OptionIdentifier.create("celeritas", "quick_access");
    private final AtomicReference<OptionIdentifier<Void>> tabFrameSelectedTab = new AtomicReference<>(QUICK_ACCESS);
    private final AtomicReference<Integer> tabFrameScrollBarOffset = new AtomicReference<>(0);
    private final AtomicReference<Integer> optionPageScrollBarOffset = new AtomicReference<>(0);
    private final Map<OptionIdentifier<Void>, Integer> pageScrollOffsets = new HashMap<>();
    private final Map<Option<?>, String> favoriteKeys = new IdentityHashMap<>();

    public final GuiScreen prevScreen;
    private final List<OptionPage> pages = new ArrayList<>();
    private final List<OptionPage> rootPages = new ArrayList<>();
    private final List<OptionPage> addonPages;
    private final List<AddonCatalog.Entry> addonEntries;
    private AbstractFrame frame;
    private FlatButtonWidget applyButton, closeButton, undoButton;
    private FooterFrame footerFrame;
    private int shaderFolderWidth, shaderRefreshWidth, shaderBackWidth, shaderResetWidth;
    private int footerUndoWidth, footerApplyWidth, footerCloseWidth;
    private TabFrame tabFrame;
    private int sidebarWidth;
    private final ShaderOptionsMenu shaderMenu;

    private SearchTextFieldComponent searchTextField;
    private final SearchTextFieldModel searchTextModel;

    private double lastMouseX = -1;
    private double lastMouseY = -1;
    private Element capturedElement;
    private Element focusedElement;
    private int capturedOffsetX;
    private int capturedOffsetY;

    public CeleritasVideoOptionsScreen(GuiScreen prev) {
        this.prevScreen = prev;
        this.rootPages.add(SodiumGameOptionPages.display());
        this.rootPages.add(SodiumGameOptionPages.appearance());
        this.rootPages.add(SodiumGameOptionPages.performance());
        this.rootPages.add(SodiumGameOptionPages.advanced());
        this.pages.addAll(this.rootPages);
        this.pages.addAll(SodiumGameOptionPages.addonPages());

        this.shaderMenu = ShaderModBridge.isShaderModPresent() ? new ShaderOptionsMenu(this, this.optionPageScrollBarOffset) : null;
        if (this.shaderMenu != null) this.pages.add(this.shaderMenu.globals());
        OptionGUIConstructionEvent.BUS.post(new OptionGUIConstructionEvent(this.pages));
        this.addonPages = this.pages.stream().filter(page -> !this.rootPages.contains(page))
                .filter(page -> this.shaderMenu == null || page != this.shaderMenu.globals()).toList();
        this.addonEntries = AddonCatalog.entries(this.addonPages);
        for (OptionPage page : this.pages) {
            for (int groupIndex = 0; groupIndex < page.getGroups().size(); groupIndex++) {
                OptionGroup group = page.getGroups().get(groupIndex);
                for (int optionIndex = 0; optionIndex < group.getOptions().size(); optionIndex++) {
                    Option<?> option = group.getOptions().get(optionIndex);
                    this.favoriteKeys.putIfAbsent(option, OptionIdentifier.isPresent(option.getId())
                            ? option.getId().toString() : page.getId() + "/" + groupIndex + "/" + optionIndex);
                }
            }
        }

        this.searchTextModel = new SearchTextFieldModel(this.pages, this);
    }

    public Stream<Option<?>> getSearchOptions() {
        Stream<Option<?>> options = this.pages.stream().flatMap(page -> page.getOptions().stream());
        return this.shaderMenu == null ? options : Stream.concat(options, this.shaderMenu.searchOptions());
    }

    public Comparator<Option<?>> getSearchOrder() {
        return this.searchTextModel.getOptionComparator();
    }

    private String favoriteKey(Option<?> option) {
        return this.favoriteKeys.computeIfAbsent(option, value -> value.getId().toString());
    }

    public boolean isOptionFavorite(Option<?> option) {
        return CeleritasVintage.options().favoriteOptions.contains(this.favoriteKey(option));
    }

    public boolean canFavoriteOption(Option<?> option) {
        return this.shaderMenu == null || this.shaderMenu.canFavorite(option);
    }

    public void toggleOptionFavorite(Option<?> option) {
        SodiumGameOptions config = CeleritasVintage.options();
        if (config.isReadOnly() || !this.canFavoriteOption(option)) return;
        String key = this.favoriteKey(option);
        int index = config.favoriteOptions.indexOf(key);
        SodiumGameOptions.ShaderFavorite previous = config.favoriteShaderOptions.get(key);
        SodiumGameOptions.ShaderFavorite snapshot = index < 0 && this.shaderMenu != null
                ? this.shaderMenu.favoriteSnapshot(option) : null;
        if (index >= 0) config.favoriteOptions.remove(index);
        else config.favoriteOptions.add(key);
        if (index >= 0) config.favoriteShaderOptions.remove(key);
        else if (snapshot != null) config.favoriteShaderOptions.put(key, snapshot);
        try {
            SodiumGameOptions.writeToDisk(config);
        } catch (IOException e) {
            if (index >= 0) config.favoriteOptions.add(index, key);
            else config.favoriteOptions.remove(key);
            if (previous == null) config.favoriteShaderOptions.remove(key);
            else config.favoriteShaderOptions.put(key, previous);
            throw new RuntimeException("Couldn't save Quick Access favorites", e);
        }
        this.initGui();
    }

    public void moveOptionFavorite(Option<?> option, Option<?> neighbor) {
        SodiumGameOptions config = CeleritasVintage.options();
        if (config.isReadOnly()) return;
        int from = config.favoriteOptions.indexOf(this.favoriteKey(option));
        int to = config.favoriteOptions.indexOf(this.favoriteKey(neighbor));
        if (from < 0 || to < 0 || from == to) return;
        Collections.swap(config.favoriteOptions, from, to);
        try {
            SodiumGameOptions.writeToDisk(config);
        } catch (IOException e) {
            Collections.swap(config.favoriteOptions, from, to);
            throw new RuntimeException("Couldn't save Quick Access order", e);
        }
        this.initGui();
    }

    public void openShaderPackSettings() {
        this.tabFrameSelectedTab.set(OptionIdentifier.create("celeritas", "shader_pack_settings"));
        this.clearSearch();
    }

    void openShaderPackSelection() {
        this.tabFrameSelectedTab.set(OptionIdentifier.create("celeritas", "shader_pack_selection"));
        this.clearSearch();
    }

    private Tab<AbstractFrame> quickAccessTab() {
        SodiumGameOptions config = CeleritasVintage.options();
        Map<String, Option<?>> available = new HashMap<>();
        this.pages.stream().flatMap(page -> page.getOptions().stream())
                .forEach(option -> available.putIfAbsent(this.favoriteKey(option), option));
        if (this.shaderMenu != null) {
            this.shaderMenu.quickAccessOptions().forEach((key, option) -> {
                this.favoriteKeys.put(option, key);
                available.put(key, option);
            });
        }
        OptionGroup.Builder group = OptionGroup.createBuilder();
        boolean hasFavorites = false;
        for (String key : config.favoriteOptions) {
            Option<?> option = available.get(key);
            if (option != null) {
                group.add(option);
                hasFavorites = true;
            }
        }
        OptionPage page = new OptionPage(QUICK_ACCESS, ComponentUtil.translatable("celeritas.options.pages.quick_access"),
                hasFavorites ? ImmutableList.of(group.build()) : ImmutableList.of());
        return new Tab.Builder<AbstractFrame>().setId(QUICK_ACCESS).setTitle(page.getName())
                .setFrameFunction(dim -> {
                    if (this.shaderMenu == null || this.shaderMenu.selectedPack() == null) {
                        return this.quickAccessOptionsFrame(dim, page);
                    }
                    int toggleHeight = Math.min(18, Math.max(0, dim.height()));
                    return BasicFrame.createBuilder().setDimension(dim)
                            .addChild(area -> this.shaderMenu.createQuickAccessToggle(area.withHeight(toggleHeight)))
                            .addChild(area -> this.quickAccessOptionsFrame(
                                    new Dim2i(area.x(), area.y() + toggleHeight, area.width(),
                                            Math.max(0, area.height() - toggleHeight)), page))
                            .build();
                }).build();
    }

    private ScrollableFrame quickAccessOptionsFrame(Dim2i dim, OptionPage page) {
        return ScrollableFrame.createBuilder().setDimension(dim)
                .setFrame(new QuickAccessFrame(dim, page))
                .setScrollBarGap(MenuHeaderLayout.PANE_GAP)
                .setVerticalScrollBarOffset(this.optionPageScrollBarOffset).build();
    }

    public ITextComponent getOptionWarning(Option<?> option) {
        return OptionWarnings.getWarning(option);
    }

    public int getOptionScrollOffset() {
        return this.optionPageScrollBarOffset.get();
    }

    public int getOptionTooltipBottom() {
        return this.footerFrame.getDimensions().y() - FOOTER_GAP;
    }

    public void clearSearch() {
        this.searchTextModel.clear();
    }

    public void rebuildUI() {
        this.searchTextModel.refreshResults();
        this.optionPageScrollBarOffset.set(0);
        this.tabFrameScrollBarOffset.set(0);
        this.initGui();
    }

    @Override
    public void initGui() {
        boolean focusSearch = this.searchTextField == null || this.searchTextField.isFocused();
        this.setFocusedElement(null);
        this.capturedElement = null;
        this.frame = this.parentFrameBuilder().build();
        if (focusSearch) {
            this.setFocusedElement(this.searchTextField);
        }
        this.updateControls();
    }

    private static final int MAXIMUM_WIDTH = 550;
    private static final int MAXIMUM_HEIGHT = 440;
    private static final int FOOTER_HEIGHT = 20;
    private static final int FOOTER_GAP = 4;

    protected BasicFrame.Builder parentFrameBuilder() {


        int newWidth = Math.max(1, Math.min(this.width - 16, MAXIMUM_WIDTH));
        int newHeight = Math.max(80, Math.min(this.height - 16, MAXIMUM_HEIGHT));

        Dim2i basicFrameDim = new Dim2i((this.width - newWidth) / 2, (this.height - newHeight) / 2, newWidth, newHeight);
        Dim2i tabFrameDim = new Dim2i(basicFrameDim.x(), basicFrameDim.y() + MenuHeaderLayout.HEIGHT,
                basicFrameDim.width(), basicFrameDim.height() - MenuHeaderLayout.HEIGHT - FOOTER_HEIGHT - FOOTER_GAP);

        this.footerUndoWidth = this.minimumFooterWidth(ComponentUtil.translatable("sodium.options.buttons.undo"));
        this.footerApplyWidth = this.minimumFooterWidth(ComponentUtil.translatable("sodium.options.buttons.apply"));
        this.footerCloseWidth = this.minimumFooterWidth(ComponentUtil.translatable("gui.done"));
        if (this.shaderMenu != null) {
            this.shaderFolderWidth = this.minimumFooterWidth(ShaderOptionsMenu.text("open_folder"));
            this.shaderRefreshWidth = this.minimumFooterWidth(ShaderOptionsMenu.text("refresh"));
            this.shaderBackWidth = this.minimumFooterWidth(ShaderOptionsMenu.text("back"));
            this.shaderResetWidth = this.minimumFooterWidth(ShaderOptionsMenu.text("reset"));
        }

        BasicFrame.Builder basicFrameBuilder = this.parentBasicFrameBuilder(basicFrameDim, tabFrameDim);

        basicFrameBuilder.addChild(dim -> {
            this.searchTextField = new SearchTextFieldComponent(
                    MenuHeaderLayout.searchBounds(this.tabFrame.getDimensions(), this.tabFrame.getFrameSection()),
                    this.pages, this.searchTextModel);
            return this.searchTextField;
        });

        return basicFrameBuilder;
    }

    private boolean canShowPage(OptionPage page) {
        if (page.getGroups().isEmpty()) {
            return false;
        }

        // Check if any options on this page are visible
        var predicate = searchTextModel.getOptionPredicate();

        for (OptionGroup group : page.getGroups()) {
            for (Option<?> option : group.getOptions()) {
                if (predicate.test(option)) {
                    return true;
                }
            }
        }

        return false;
    }

    private AbstractFrame createTabFrame(Dim2i tabFrameDim) {
        return TabFrame.createBuilder()
                .setDimension(tabFrameDim)
                .setHeaderHeight(MenuHeaderLayout.HEIGHT)
                .setSidebarWidth(this.sidebarWidth)
                .shouldRenderOutline(false)
                .setTabSectionScrollBarOffset(tabFrameScrollBarOffset)
                .setTabSectionSelectedTab(tabFrameSelectedTab)
                .setContentScrollBarOffset(this.optionPageScrollBarOffset)
                .setPageScrollOffsets(this.pageScrollOffsets)
                .setLinkHandler(this::openExternalLink)
                .addTabs(tabs -> {
                    var filter = this.searchTextModel.getOptionPredicate();
                    if (!this.searchTextModel.isSearching()) tabs.put("celeritas", this.quickAccessTab());
                    this.rootPages.stream().limit(3).filter(this.pages::contains).filter(this::canShowPage)
                            .forEach(page -> tabs.put("celeritas", Tab.createBuilder().from(page, filter, this.optionPageScrollBarOffset)));
                    if (this.shaderMenu != null) {
                        this.shaderMenu.addTabs(tabs, this.searchTextModel.isSearching(), filter);
                        if (this.canShowPage(this.shaderMenu.globals())) {
                            tabs.put(ShaderOptionsMenu.SECTION, Tab.createBuilder()
                                    .from(this.shaderMenu.globals(), filter, this.optionPageScrollBarOffset));
                        }
                    }
                    if (!this.searchTextModel.isSearching()) {
                        tabs.put("celeritas_addons", new Tab.Builder<ScrollableFrame>()
                                .setId(OptionIdentifier.create("celeritas", "addons"))
                                .setTitle(ComponentUtil.translatable("celeritas.options.pages.addons"))
                                .setFrameFunction(dim -> ScrollableFrame.createBuilder().setDimension(dim)
                                        .setFrame(new AddonCatalogFrame(dim, this.addonEntries,
                                                page -> this.tabFrame.openPage(page), this::openExternalLink))
                                        .setScrollBarGap(MenuHeaderLayout.PANE_GAP)
                                        .setVerticalScrollBarOffset(this.optionPageScrollBarOffset).build())
                                .build());
                    }
                    this.addonPages.stream().filter(this::canShowPage).forEach(page ->
                            tabs.put("celeritas_addons", Tab.createBuilder().from(page, filter, this.optionPageScrollBarOffset)));
                    this.rootPages.stream().skip(3).filter(this.pages::contains).filter(this::canShowPage)
                            .forEach(page -> tabs.put("celeritas_advanced",
                                    Tab.createBuilder().from(page, filter, this.optionPageScrollBarOffset)));
                })
                .build();
    }

    private void openExternalLink(String url) {
        this.mc.displayGuiScreen(new GuiConfirmOpenLink((confirmed, id) -> {
            this.mc.displayGuiScreen(this);
            if (confirmed && !Sys.openURL(url)) {
                CeleritasVintage.logger().warn("Unable to open menu link: {}", url);
            }
        }, url, 0, true));
    }

    public int shaderFooterSpace(int paneWidth) {
        int auxiliaryWidth = switch (this.footerMode()) {
            case PACKS -> this.shaderFolderWidth + this.shaderRefreshWidth + FOOTER_GAP;
            case SEARCH_SETTINGS -> this.shaderResetWidth;
            case SETTINGS -> this.shaderBackWidth + this.shaderResetWidth + FOOTER_GAP;
            case STANDARD -> 0;
        };
        int primaryWidth = this.footerUndoWidth + this.footerApplyWidth + this.footerCloseWidth + FOOTER_GAP * 2;
        return auxiliaryWidth > 0 && paneWidth < auxiliaryWidth + FOOTER_GAP * 2 + primaryWidth
                ? FOOTER_HEIGHT + FOOTER_GAP : 0;
    }

    private int minimumFooterWidth(ITextComponent label) {
        return this.fontRenderer.getStringWidth(label.getFormattedText()) + 12;
    }

    private enum FooterMode { STANDARD, PACKS, SETTINGS, SEARCH_SETTINGS }

    private FooterMode footerMode() {
        OptionIdentifier<Void> tab = this.tabFrameSelectedTab.get();
        if (this.shaderMenu == null || tab == null || !tab.getModId().equals("celeritas")) return FooterMode.STANDARD;
        if (tab.getPath().equals("shader_pack_selection")) return FooterMode.PACKS;
        if (!tab.getPath().equals("shader_pack_settings") || !this.shaderMenu.hasPackSettings()) return FooterMode.STANDARD;
        return this.searchTextModel.isSearching() ? FooterMode.SEARCH_SETTINGS : FooterMode.SETTINGS;
    }

    public BasicFrame.Builder parentBasicFrameBuilder(Dim2i parentBasicFrameDim, Dim2i tabFrameDim) {
        return BasicFrame.createBuilder()
                .setDimension(parentBasicFrameDim)
                .shouldRenderOutline(false)
                .addChild(parentDim -> {
                    this.tabFrame = (TabFrame) this.createTabFrame(tabFrameDim);
                    if (this.sidebarWidth == 0) {
                        this.sidebarWidth = tabFrameDim.width() - this.tabFrame.getFrameSection().width();
                    }
                    return this.tabFrame;
                })
                .addChild(dim -> {
                    this.footerFrame = new FooterFrame();
                    return this.footerFrame;
                })
                .addChild(dim -> {
                    Dim2i pane = this.tabFrame.getFrameSection();
                    List<String> lines = AbstractWidget.split(
                            ComponentUtil.translatable("celeritas.search_no_results").getFormattedText(), Math.max(1, pane.width() - 12));
                    return new AbstractWidget() {
                        @Override
                        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                            if (!searchTextModel.isSearching() || tabFrame.getSelectedFrame() != null) return;
                            this.drawRect(graphics, pane.x(), pane.y(), pane.getLimitX(), pane.getLimitY(), 0x90000000);
                            for (int i = 0; i < lines.size(); i++) {
                                this.drawString(graphics, lines.get(i), pane.x() + 6, pane.y() + 6 + i * this.font.FONT_HEIGHT, 0xFFAAAAAA);
                            }
                        }
                    };
                });

    }

    private final class FooterFrame extends AbstractFrame {
        private FooterMode layoutMode;
        private Dim2i layoutPane;
        private int layoutY;

        FooterFrame() {
            super(new Dim2i(0, 0, 0, 0), false);
            this.ensureLayout();
        }

        void ensureLayout() {
            FooterMode mode = footerMode();
            Dim2i pane = tabFrame.getFrameSection();
            int y = tabFrame.getDimensions().getLimitY() + FOOTER_GAP;
            if (mode == this.layoutMode && pane.equals(this.layoutPane) && y == this.layoutY) return;
            this.layoutMode = mode;
            this.layoutPane = pane;
            this.layoutY = y;
            this.children.clear();
            this.drawable.clear();
            this.controlElements.clear();
            int auxiliaryCount = mode == FooterMode.PACKS || mode == FooterMode.SETTINGS ? 2
                    : mode == FooterMode.SEARCH_SETTINGS ? 1 : 0;
            int[] widths = new int[auxiliaryCount + 3];
            if (mode == FooterMode.PACKS) {
                widths[0] = shaderFolderWidth;
                widths[1] = shaderRefreshWidth;
            } else if (mode == FooterMode.SETTINGS) {
                widths[0] = shaderBackWidth;
                widths[1] = shaderResetWidth;
            } else if (mode == FooterMode.SEARCH_SETTINGS) {
                widths[0] = shaderResetWidth;
            }
            widths[auxiliaryCount] = footerUndoWidth;
            widths[auxiliaryCount + 1] = footerApplyWidth;
            widths[auxiliaryCount + 2] = footerCloseWidth;
            int extraRow = shaderFooterSpace(pane.width());
            this.dim = new Dim2i(pane.x(), y - extraRow, pane.width(), FOOTER_HEIGHT + extraRow);
            if (extraRow > 0) {
                fitWidths(pane.width() - FOOTER_GAP * (auxiliaryCount - 1), widths, 0, auxiliaryCount);
                fitWidths(pane.width() - FOOTER_GAP * 2, widths, auxiliaryCount, 3);
            } else {
                int gaps = auxiliaryCount + 2 + (auxiliaryCount > 0 ? 1 : 0);
                fitWidths(pane.width() - FOOTER_GAP * gaps, widths, 0, widths.length);
            }
            int auxiliaryY = y - extraRow;
            if (mode == FooterMode.PACKS) {
                this.addButton(new Dim2i(pane.x(), auxiliaryY, widths[0], FOOTER_HEIGHT),
                        ShaderOptionsMenu.text("open_folder"), () -> {
                            if (tabFrame.getSelectedFrame() instanceof ShaderPackSelectionFrame selection) selection.openFolder();
                        });
                this.addButton(new Dim2i(pane.x() + widths[0] + FOOTER_GAP, auxiliaryY, widths[1], FOOTER_HEIGHT),
                        ShaderOptionsMenu.text("refresh"), () -> {
                            if (tabFrame.getSelectedFrame() instanceof ShaderPackSelectionFrame selection) selection.refreshPacks();
                        });
            } else if (mode == FooterMode.SETTINGS) {
                this.addButton(new Dim2i(pane.x(), auxiliaryY, widths[0], FOOTER_HEIGHT),
                        ShaderOptionsMenu.text("back"), shaderMenu::goBack);
                this.addButton(new Dim2i(pane.x() + widths[0] + FOOTER_GAP, auxiliaryY, widths[1], FOOTER_HEIGHT),
                        ShaderOptionsMenu.text("reset"), shaderMenu::resetPackOptions);
            } else if (mode == FooterMode.SEARCH_SETTINGS) {
                this.addButton(new Dim2i(pane.x(), auxiliaryY, widths[0], FOOTER_HEIGHT),
                        ShaderOptionsMenu.text("reset"), shaderMenu::resetPackOptions);
            }
            int x = pane.getLimitX() - widths[auxiliaryCount] - widths[auxiliaryCount + 1]
                    - widths[auxiliaryCount + 2] - FOOTER_GAP * 2;
            undoButton = this.addButton(new Dim2i(x, y, widths[auxiliaryCount], FOOTER_HEIGHT),
                    ComponentUtil.translatable("sodium.options.buttons.undo"), CeleritasVideoOptionsScreen.this::undoChanges);
            x += widths[auxiliaryCount] + FOOTER_GAP;
            applyButton = this.addButton(new Dim2i(x, y, widths[auxiliaryCount + 1], FOOTER_HEIGHT),
                    ComponentUtil.translatable("sodium.options.buttons.apply"), CeleritasVideoOptionsScreen.this::applyChanges);
            x += widths[auxiliaryCount + 1] + FOOTER_GAP;
            closeButton = this.addButton(new Dim2i(x, y, widths[auxiliaryCount + 2], FOOTER_HEIGHT),
                    ComponentUtil.translatable("gui.done"), CeleritasVideoOptionsScreen.this::onClose);
            super.buildFrame();
        }

        private static void fitWidths(int available, int[] widths, int start, int count) {
            int budget = Math.max(0, available);
            int total = 0;
            for (int i = start; i < start + count; i++) total += widths[i];
            int remaining = budget;
            if (total > budget) {
                for (int i = start; i < start + count; i++) {
                    int width = i == start + count - 1 ? remaining : (int) ((long) widths[i] * budget / total);
                    widths[i] = width;
                    remaining -= width;
                }
            } else {
                remaining -= total;
                for (int i = start; i < start + count; i++) {
                    int extra = Math.min(remaining / (start + count - i), Math.max(65, widths[i]) - widths[i]);
                    widths[i] += extra;
                    remaining -= extra;
                }
            }
        }

        private FlatButtonWidget addButton(Dim2i bounds, ITextComponent label, Runnable action) {
            String full = label.getFormattedText();
            int available = Math.max(0, bounds.width() - 12);
            FlatButtonWidget button;
            if (this.font.getStringWidth(full) <= available) {
                button = new FlatButtonWidget(bounds, label, action);
            } else {
                String suffix = available >= this.font.getStringWidth("...") ? "..." : "";
                String shown = this.font.trimStringToWidth(full, Math.max(0, available - this.font.getStringWidth(suffix))) + suffix;
                List<String> lines = split(full, Math.max(1, Math.min(300, CeleritasVideoOptionsScreen.this.width - 16)));
                int widest = 0;
                for (String line : lines) widest = Math.max(widest, this.font.getStringWidth(line));
                int tooltipWidth = widest + 8;
                int tooltipHeight = lines.size() * (this.font.FONT_HEIGHT + 2) + 8;
                button = new FlatButtonWidget(bounds, ComponentUtil.literal(shown), action) {
                    private final Consumer<GuiGraphics> tooltipRenderer = this::renderTooltip;

                    @Override
                    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                        super.render(graphics, mouseX, mouseY, delta);
                        if (this.isMouseOver(mouseX, mouseY)) graphics.deferTooltip(this.tooltipRenderer);
                    }

                    private void renderTooltip(GuiGraphics graphics) {
                        int x = Math.clamp(bounds.getLimitX() - tooltipWidth, 4,
                                Math.max(4, CeleritasVideoOptionsScreen.this.width - tooltipWidth - 4));
                        int y = Math.max(4, bounds.y() - tooltipHeight - FOOTER_GAP);
                        this.drawRect(graphics, x, y, x + tooltipWidth, y + tooltipHeight, 0xF0000000);
                        this.drawBorder(graphics, x, y, x + tooltipWidth, y + tooltipHeight, DefaultColors.ELEMENT_ACTIVATED);
                        for (int i = 0; i < lines.size(); i++) {
                            this.drawString(graphics, lines.get(i), x + 4, y + 4 + i * (this.font.FONT_HEIGHT + 2), 0xFFFFFFFF);
                        }
                    }
                };
            }
            this.children.add(button);
            return button;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float delta) {
        this.drawDefaultBackground();

        this.updateControls();

        GuiGraphics graphics = new GuiGraphics();
        this.frame.render(graphics, mouseX, mouseY, delta);
        if (this.shaderMenu != null) this.shaderMenu.renderStatus(graphics, this.tabFrame.getFrameSection());
        graphics.renderTooltip();
    }

    private void updateControls() {
        boolean undoableChanges = this.getAllOptions().anyMatch(Option::hasChanged)
                || this.shaderMenu != null && this.shaderMenu.hasUndoableChanges();
        boolean hasChanges = undoableChanges || this.shaderMenu != null && this.shaderMenu.hasPendingRendererReload();
        this.footerFrame.ensureLayout();

        this.applyButton.setEnabled(hasChanges);
        this.undoButton.setEnabled(undoableChanges);
        this.closeButton.setEnabled(!hasChanges);
    }


    private Stream<Option<?>> getAllOptions() {
        Stream<Option<?>> options = this.pages.stream().flatMap(s -> s.getOptions().stream());
        return this.shaderMenu == null ? options : Stream.concat(options, this.shaderMenu.options());
    }

    private void applyChanges() {
        HashSet<OptionStorage<?>> dirtyStorages = new HashSet<>();
        EnumSet<OptionFlag> flags = EnumSet.noneOf(OptionFlag.class);
        boolean shaderGlobalsChanged = this.shaderMenu != null
                && this.shaderMenu.globals().getOptions().stream().anyMatch(Option::hasChanged);

        this.getAllOptions().forEach((option -> {
            if (!option.hasChanged()) {
                return;
            }

            option.applyChanges();

            flags.addAll(option.getFlags());
            dirtyStorages.add(option.getStorage());
        }));

        if (!dirtyStorages.isEmpty()) {
            BenchmarkRecorder.markToggleChange();
        }

        for (OptionStorage<?> storage : dirtyStorages) {
            storage.save(flags);
        }

        Minecraft client = Minecraft.getMinecraft();

        if (client.world != null && flags.contains(OptionFlag.REQUIRES_RENDERER_RELOAD)) {
            client.renderGlobal.loadRenderers();
        }

        if (flags.contains(OptionFlag.REQUIRES_ASSET_RELOAD)) {
            client.getTextureMapBlocks().setMipmapLevels(this.mc.gameSettings.mipmapLevels);
            client.refreshResources();
        }
        if (this.shaderMenu != null) {
            this.shaderMenu.apply(shaderGlobalsChanged || flags.contains(OptionFlag.REQUIRES_SHADER_PIPELINE_RELOAD));
        }

    }

    private void undoChanges() {
        this.getAllOptions().forEach(Option::reset);
        if (this.shaderMenu != null) this.shaderMenu.undo();
    }


    public boolean shouldCloseOnEsc() {
        return this.getAllOptions().noneMatch(Option::hasChanged)
                && (this.shaderMenu == null || !this.shaderMenu.hasChanges());
    }

    public void onClose() {
        this.mc.displayGuiScreen(this.prevScreen);
        super.onGuiClosed();
    }

    public static CeleritasVideoOptionsScreen shaders(GuiScreen parent) {
        CeleritasVideoOptionsScreen screen = new CeleritasVideoOptionsScreen(parent);
        screen.tabFrameSelectedTab.set(OptionIdentifier.create("celeritas", "shader_pack_selection"));
        return screen;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        this.setFocusedElement(null);
        super.mouseClicked(mouseX, mouseY, mouseButton);
        this.updateControls();
        this.capturedElement = null;
        AbstractFrame clickedFrame = this.frame;
        processMouseClick(clickedFrame, 0, 0, mouseX, mouseY, mouseButton);
        if (this.frame == clickedFrame) {
            if (this.capturedElement == this.searchTextField
                    || this.capturedElement instanceof ControlElement<?> control
                    && control.getOption().getControl() instanceof SliderControl) {
                this.setFocusedElement(this.capturedElement);
            }
        } else {
            this.capturedElement = null;
        }
    }

    private void setFocusedElement(Element element) {
        if (this.focusedElement != null) {
            this.focusedElement.setFocused(false);
        }
        this.focusedElement = element;
        if (element != null) {
            element.setFocused(true);
        }
    }


    @Override
    protected void mouseReleased(int mouseX, int mouseY, int mouseButton) {
        super.mouseReleased(mouseX, mouseY, mouseButton);
        if (this.capturedElement != null) {
            this.capturedElement.mouseReleased(mouseX + this.capturedOffsetX, mouseY + this.capturedOffsetY, mouseButton);
        }
        this.capturedElement = null;
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        super.mouseClickMove(mouseX, mouseY, clickedMouseButton, timeSinceLastClick);

        double dx = lastMouseX >= 0 ? mouseX - lastMouseX : 0;
        double dy = lastMouseY >= 0 ? mouseY - lastMouseY : 0;
        if (this.capturedElement != null) {
            this.capturedElement.mouseDragged(mouseX + this.capturedOffsetX, mouseY + this.capturedOffsetY,
                    clickedMouseButton, dx, dy);
        }

        lastMouseX = mouseX;
        lastMouseY = mouseY;
    }

    @Override
    public void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (this.shouldCloseOnEsc()) this.onClose();
            return;
        }
        if (this.searchTextField.isFocused()) {
            if (!this.searchTextField.keyPressed(keyCode)) {
                this.searchTextField.charTyped(typedChar);
            }
            return;
        }
        super.keyTyped(typedChar, keyCode);
        if (keyCode == Keyboard.KEY_P && isShiftKeyDown() && this.shouldCloseOnEsc()) {
            this.mc.displayGuiScreen(new GuiVideoSettings(this.prevScreen, this.mc.gameSettings));
            return;
        }

        processKeyInput(this.frame, typedChar, keyCode);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();

        int dWheel = Mouse.getEventDWheel();
        if (dWheel != 0) {
            int mouseX = Mouse.getEventX() * this.width / this.mc.displayWidth;
            int mouseY = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            double scrollDelta = dWheel > 0 ? 1 : -1;

            processMouseScroll(this.frame, 0, 0, mouseX, mouseY, scrollDelta);
        }
    }

    private boolean processMouseClick(Element element, int offsetX, int offsetY, int mouseX, int mouseY, int mouseButton) {
        int localMouseX = mouseX + offsetX;
        int localMouseY = mouseY + offsetY;
        if ((element instanceof TabFrame || element instanceof ScrollableFrame)
                && !element.isMouseOver(localMouseX, localMouseY)) return false;
        if (element.mouseClicked(localMouseX, localMouseY, mouseButton)) {
            this.capturedElement = element;
            this.capturedOffsetX = offsetX;
            this.capturedOffsetY = offsetY;
            return true;
        }
        if (element instanceof ScrollableFrame scroll) {
            if (!scroll.getViewportDimension().containsCursor(localMouseX, localMouseY)) return false;
            offsetX += scroll.getHorizontalScrollOffset();
            offsetY += scroll.getVerticalScrollOffset();
        }
        for (Element child : element.children()) {
            if (processMouseClick(child, offsetX, offsetY, mouseX, mouseY, mouseButton)) return true;
        }
        return false;
    }

    private void processKeyInput(Element element, char typedChar, int keyCode) {
        new ArrayList<>(element.children()).forEach(child -> {
            child.keyPressed(keyCode);
            child.charTyped(typedChar);
            processKeyInput(child, typedChar, keyCode);
        });
    }

    private boolean processMouseScroll(Element element, int offsetX, int offsetY, int mouseX, int mouseY, double scrollDelta) {
        int localMouseX = mouseX + offsetX;
        int localMouseY = mouseY + offsetY;
        if ((element instanceof TabFrame || element instanceof ScrollableFrame)
                && !element.isMouseOver(localMouseX, localMouseY)) return false;
        if (element.mouseScrolled(localMouseX, localMouseY, scrollDelta)) return true;
        if (element instanceof ScrollableFrame scroll) {
            if (!scroll.getViewportDimension().containsCursor(localMouseX, localMouseY)) return false;
            offsetX += scroll.getHorizontalScrollOffset();
            offsetY += scroll.getVerticalScrollOffset();
        }
        for (Element child : element.children()) {
            if (processMouseScroll(child, offsetX, offsetY, mouseX, mouseY, scrollDelta)) return true;
        }
        return false;
    }

    @Override
    public void onResize(Minecraft mcIn, int w, int h){
        this.searchTextModel.refreshResults();
        this.optionPageScrollBarOffset.set(0);
        this.tabFrameScrollBarOffset.set(0);
        super.onResize(mcIn, w, h);
    }
}
