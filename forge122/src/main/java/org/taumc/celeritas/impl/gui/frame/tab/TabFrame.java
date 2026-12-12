package org.taumc.celeritas.impl.gui.frame.tab;

import com.google.common.collect.Multimap;
import com.google.common.collect.MultimapBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextFormatting;
import org.apache.commons.lang3.Validate;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.impl.gui.OptionGroupNames;
import org.taumc.celeritas.impl.gui.MenuIcons;
import org.taumc.celeritas.impl.gui.MenuHeaderLayout;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.frame.AbstractFrame;
import org.taumc.celeritas.impl.gui.frame.OptionPageFrame;
import org.taumc.celeritas.impl.gui.frame.ScrollableFrame;
import org.taumc.celeritas.impl.gui.theme.DefaultColors;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.gui.widgets.IconButtonWidget;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.Dim2i;

public class TabFrame extends AbstractFrame {
    private record Category(ITextComponent title, MenuIcons icon, List<Tab<?>> tabs, boolean overview, boolean expandable) {
        Tab<?> firstAvailable() {
            for (Tab<?> tab : this.tabs) if (tab.isSelectable()) return tab;
            return null;
        }
    }

    private enum HeaderLink {
        WIKI(MenuIcons.BOOK, "wiki", "https://wiki.landon9999.me/voxtavium/"),
        BUG_REPORT(MenuIcons.BUG, "bug_report", "https://codeberg.org/landon9999/Voxtavium/issues"),
        DISCORD(MenuIcons.DISCORD, "discord", "https://discord.gg/JFQgw4kSvV");

        private final MenuIcons icon;
        private final String tooltipKey;
        private final String url;

        HeaderLink(MenuIcons icon, String key, String url) {
            this.icon = icon;
            this.tooltipKey = "celeritas.menu.links." + key;
            this.url = url;
        }
    }

    private record SidebarLabel(List<String> lines, int width, int textTop, int iconTop, int underlineY,
                                boolean clipped, int height) {
        private static SidebarLabel create(List<String> lines, int width, int fontHeight, boolean clipped, boolean root) {
            int textHeight = lines.size() * (fontHeight + 1) - 1;
            int contentHeight = Math.max(MenuIcons.SIZE, textHeight);
            int height = Math.max(root ? 20 : 18, contentHeight + 6);
            int textTop = height / 2 - textHeight / 2;
            int iconTop = height / 2 - MenuIcons.SIZE / 2;
            int underlineY = Math.max(textTop + textHeight, iconTop + MenuIcons.SIZE) + 2;
            return new SidebarLabel(lines, width, textTop, iconTop, underlineY, clipped, height);
        }
    }

    private record SidebarRow(ITextComponent title, MenuIcons icon, int iconIndent, boolean root, String indicator,
                              Runnable action, Supplier<Boolean> selected, Supplier<Boolean> available,
                              Supplier<ITextComponent> unavailableReason, SidebarLabel label) {
    }

    private record SidebarLayout(List<SidebarRow> rows, int width, int height, int selectedY, int selectedHeight) {
        private int scrollOffset(int offset, int viewportHeight) {
            if (this.selectedY < offset || this.selectedHeight > viewportHeight) return this.selectedY;
            return Math.max(offset, this.selectedY + this.selectedHeight - viewportHeight);
        }
    }

    private static final HeaderLink[] HEADER_LINKS = HeaderLink.values();
    private static final int ROOT_ICON_INDENT = 5;
    private static final int TRAILING_SPACE = 8;
    private static final int INDICATOR_SPACE = 10;
    private static final int SIDEBAR_SCROLLBAR_SPACE = 11;

    private final Dim2i tabSection;
    private final Dim2i frameSection;
    private final List<Category> categories = new ArrayList<>();
    private final Runnable onSetTab;
    private final AtomicReference<OptionIdentifier<Void>> selectedTabId;
    private final AtomicReference<Integer> sidebarOffset;
    private final AtomicReference<Integer> contentOffset;
    private final Map<OptionIdentifier<Void>, Integer> scrollOffsets;
    private final Consumer<String> openLink;
    private Tab<?> selectedTab;
    private Category selectedCategory;
    private AbstractFrame selectedFrame;
    private ScrollableFrame sidebarFrame;
    private OptionGroup selectedGroup;
    private int selectedGroupOffset;
    private boolean categoryExpanded = true;
    private OptionGroup highlightedGroup;

    public TabFrame(Dim2i dim, int headerHeight, int sidebarWidth, boolean renderOutline,
                    Multimap<String, Tab<?>> tabs, Runnable onSetTab,
                    AtomicReference<OptionIdentifier<Void>> selectedTabId,
                    AtomicReference<Integer> sidebarOffset, AtomicReference<Integer> contentOffset,
                    Map<OptionIdentifier<Void>, Integer> scrollOffsets, Consumer<String> openLink) {
        super(new Dim2i(dim.x(), dim.y() - headerHeight, dim.width(), dim.height() + headerHeight), renderOutline);
        this.onSetTab = onSetTab;
        this.selectedTabId = selectedTabId;
        this.sidebarOffset = sidebarOffset;
        this.contentOffset = contentOffset;
        this.scrollOffsets = scrollOffsets;
        this.openLink = openLink;
        for (var entry : tabs.asMap().entrySet()) {
            List<Tab<?>> pages = List.copyOf(entry.getValue());
            if (entry.getKey().equals("celeritas_shaders") || entry.getKey().equals("celeritas_addons")) {
                this.categories.add(new Category(Tab.idComponent(entry.getKey()),
                        entry.getKey().equals("celeritas_shaders") ? MenuIcons.SUN : MenuIcons.PACKAGE, pages,
                        entry.getKey().equals("celeritas_addons")
                                && pages.get(0).id().equals(OptionIdentifier.create("celeritas", "addons")), true));
            } else {
                for (Tab<?> tab : pages) {
                    this.categories.add(new Category(tab.title(), MenuIcons.forPage(tab.id()), List.of(tab), false,
                            tab.page() != null));
                }
            }
        }
        int minimumWidth = 0;
        int labelSpace = ROOT_ICON_INDENT + MenuIcons.SIZE + 3 + TRAILING_SPACE
                + MenuHeaderLayout.PANE_GAP + SIDEBAR_SCROLLBAR_SPACE;
        for (Category category : this.categories) {
            minimumWidth = Math.max(minimumWidth,
                    this.font.getStringWidth(TextFormatting.BOLD + category.title().getUnformattedText()) + labelSpace
                            + (category.expandable() ? INDICATOR_SPACE : 0));
        }
        int width = MenuHeaderLayout.sidebarWidth(dim.width(), sidebarWidth, minimumWidth);
        this.tabSection = new Dim2i(dim.x(), dim.y(), width, dim.height());
        this.frameSection = new Dim2i(dim.x() + width, dim.y(), dim.width() - width, dim.height());
        this.findSelectedTab();
        this.buildFrame();
    }

    public static Builder createBuilder() {
        return new Builder();
    }

    public Dim2i getFrameSection() {
        return this.frameSection;
    }

    public AbstractFrame getSelectedFrame() {
        return this.selectedFrame;
    }

    private void findSelectedTab() {
        Tab<?> first = null;
        Category firstCategory = null;
        for (Category category : this.categories) {
            for (Tab<?> tab : category.tabs()) {
                if (!tab.isAvailable()) continue;
                if (first == null) {
                    first = tab;
                    firstCategory = category;
                }
                if (tab.id().equals(this.selectedTabId.get())) {
                    this.selectedTab = tab;
                    this.selectedCategory = category;
                    return;
                }
            }
        }
        this.selectedTab = first;
        this.selectedCategory = firstCategory;
        this.selectedTabId.set(first == null ? null : first.id());
        this.contentOffset.set(0);
    }

    public void setTab(Tab<?> tab) {
        if (!tab.isSelectable()) return;
        if (this.selectedTab != null) this.scrollOffsets.put(this.selectedTab.id(), this.contentOffset.get());
        this.contentOffset.set(this.scrollOffsets.getOrDefault(tab.id(), 0));
        this.selectedTab = tab;
        this.selectedTabId.set(tab.id());
        this.selectedGroup = null;
        this.categoryExpanded = true;
        for (Category category : this.categories) {
            if (category.tabs().contains(tab)) {
                this.selectedCategory = category;
                break;
            }
        }
        if (this.onSetTab != null) this.onSetTab.run();
        this.buildFrame();
    }

    public void openPage(OptionPage page) {
        for (Category category : this.categories) {
            for (Tab<?> tab : category.tabs()) {
                if (tab.page() == page) {
                    this.setTab(tab);
                    return;
                }
            }
        }
    }

    private ScrollableFrame optionScrollFrame() {
        return this.selectedFrame instanceof ScrollableFrame scroll
                && scroll.getContentFrame() instanceof OptionPageFrame ? scroll : null;
    }

    private List<OptionPageFrame.GroupAnchor> groupAnchors() {
        ScrollableFrame scroll = this.optionScrollFrame();
        return scroll == null ? List.of() : ((OptionPageFrame) scroll.getContentFrame()).getGroupAnchors();
    }

    private void jumpToGroup(OptionPageFrame.GroupAnchor anchor) {
        ScrollableFrame scroll = this.optionScrollFrame();
        if (scroll == null) return;
        scroll.setVerticalScrollOffset(anchor.offset());
        this.selectedGroup = anchor.group();
        this.selectedGroupOffset = scroll.getVerticalScrollOffset();
    }

    private OptionGroup activeGroup() {
        ScrollableFrame scroll = this.optionScrollFrame();
        if (scroll == null) return null;
        int offset = scroll.getVerticalScrollOffset();
        if (this.selectedGroup != null && offset == this.selectedGroupOffset) return this.selectedGroup;
        this.selectedGroup = null;
        return OptionPageFrame.activeGroup(this.groupAnchors(), offset,
                scroll.getViewportDimension().height(), scroll.getContentFrame().getDimensions().height());
    }

    private SidebarRow sidebarRow(ITextComponent title, MenuIcons icon, int iconIndent, boolean root, String indicator,
                                  Runnable action, Supplier<Boolean> selected, Supplier<Boolean> available,
                                  Supplier<ITextComponent> unavailableReason, int width) {
        int textWidth = Math.max(1, width - iconIndent - MenuIcons.SIZE - 3 - TRAILING_SPACE
                - (indicator == null ? 0 : INDICATOR_SPACE));
        List<String> lines;
        boolean clipped;
        String text = title.getFormattedText();
        if (root) {
            clipped = this.font.getStringWidth(text) > textWidth;
            if (clipped) {
                String ellipsis = this.font.trimStringToWidth("...", textWidth);
                text = this.font.trimStringToWidth(text, Math.max(0, textWidth - this.font.getStringWidth(ellipsis))) + ellipsis;
            }
            lines = List.of(text);
        } else {
            List<String> wrapped = split(text, textWidth);
            clipped = wrapped.size() > 2;
            lines = clipped ? List.of(wrapped.get(0), this.font.trimStringToWidth(wrapped.get(1),
                    Math.max(1, textWidth - this.font.getStringWidth("..."))) + "...") : List.copyOf(wrapped);
        }
        int widthUsed = 0;
        for (String line : lines) widthUsed = Math.max(widthUsed, this.font.getStringWidth(line));
        return new SidebarRow(title, icon, iconIndent, root, indicator, action, selected, available,
                unavailableReason, SidebarLabel.create(lines, widthUsed, this.font.FONT_HEIGHT, clipped, root));
    }

    private SidebarLayout sidebarLayout(int width) {
        ArrayList<SidebarRow> rows = new ArrayList<>();
        int height = 0;
        int selectedY = 0;
        int selectedHeight = 20;
        for (Category category : this.categories) {
            boolean expanded = category.expandable() && category == this.selectedCategory && this.categoryExpanded;
            String indicator = category.expandable() ? (expanded ? "-" : "+") : null;
            ITextComponent title = ComponentUtil.literal(category.title().getUnformattedText()).setStyle(new Style().setBold(true));
            SidebarRow root = this.sidebarRow(title, category.icon(), ROOT_ICON_INDENT, true, indicator, () -> {
                Tab<?> tab = category.firstAvailable();
                if (tab == null) return;
                if (category == this.selectedCategory && tab == this.selectedTab) {
                    if (!category.expandable()) return;
                    this.categoryExpanded = !this.categoryExpanded;
                    this.buildFrame();
                } else if (tab.onSelectFunction().get()) {
                    this.setTab(tab);
                }
            }, () -> category == this.selectedCategory, () -> category.firstAvailable() != null, () -> null, width);
            if (category == this.selectedCategory) {
                selectedY = height;
                selectedHeight = root.label().height();
            }
            rows.add(root);
            height += root.label().height();
            if (!expanded) continue;
            if (category.tabs().size() == 1 && !category.overview()) {
                for (OptionPageFrame.GroupAnchor anchor : this.groupAnchors()) {
                    SidebarRow row = this.sidebarRow(OptionGroupNames.title(anchor.group()), MenuIcons.forGroup(anchor.group()),
                            14, false, null, () -> this.jumpToGroup(anchor),
                            () -> this.highlightedGroup == anchor.group(), this.selectedTab::isSelectable,
                            this.selectedTab.unavailableReason(), width);
                    if (row.selected().get()) {
                        selectedY = height;
                        selectedHeight = row.label().height();
                    }
                    rows.add(row);
                    height += row.label().height();
                }
            } else {
                for (int i = category.overview() ? 1 : 0; i < category.tabs().size(); i++) {
                    Tab<?> tab = category.tabs().get(i);
                    SidebarRow row = this.sidebarRow(tab.title(), MenuIcons.forPage(tab.id()), 14, false, null, () -> {
                        if (tab.onSelectFunction().get()) this.setTab(tab);
                    }, () -> this.selectedTab == tab, tab::isSelectable, tab.unavailableReason(), width);
                    if (row.selected().get()) {
                        selectedY = height;
                        selectedHeight = row.label().height();
                    }
                    rows.add(row);
                    height += row.label().height();
                }
            }
        }
        return new SidebarLayout(List.copyOf(rows), width, height, selectedY, selectedHeight);
    }

    private final class SidebarButton extends FlatButtonWidget {
        private final SidebarRow row;
        private boolean underlineSelected;
        private ITextComponent lastReason;
        private List<String> reasonLines = List.of();
        private final int tooltipWidth = Math.min(240, TabFrame.this.dim.width() - 12);
        private final Consumer<GuiGraphics> tooltipRenderer = this::renderReason;

        SidebarButton(Dim2i dim, SidebarRow row) {
            super(dim, row.title(), row.action());
            this.row = row;
            this.setLeftAligned(true);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return this.row.available().get() && super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        protected int getLeftAlignedTextOffset() {
            return this.row.iconIndent() + MenuIcons.SIZE + 3;
        }

        @Override
        protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
            SidebarLabel label = this.row.label();
            int iconX = this.dim.x() + this.row.iconIndent();
            this.row.icon().draw(graphics, iconX, this.dim.y() + label.iconTop(), color);
            List<String> lines = label.lines();
            int lineHeight = this.font.FONT_HEIGHT + 1;
            int top = this.dim.y() + label.textTop();
            for (int i = 0; i < lines.size(); i++) {
                this.drawString(graphics, lines.get(i), x, top + i * lineHeight, color);
            }
            if (this.underlineSelected) {
                int underlineY = this.dim.y() + label.underlineY();
                this.drawRect(graphics, iconX, underlineY, x + label.width(), underlineY + 1,
                        DefaultColors.ELEMENT_ACTIVATED);
            }
            if (this.row.indicator() != null) {
                this.drawString(graphics, this.row.indicator(), this.dim.getLimitX() - INDICATOR_SPACE,
                        this.dim.getCenterY() - 4, color);
            }
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            boolean available = this.row.available().get();
            boolean selected = this.row.selected().get();
            this.underlineSelected = available && selected && !this.row.root();
            this.setEnabled(available);
            this.setSelected(selected && this.row.root());
            super.render(graphics, mouseX, mouseY, delta);
            if (!this.isHovered(mouseX, mouseY)) return;
            ITextComponent reason = available ? null : this.row.unavailableReason().get();
            if (reason == null && this.row.label().clipped()) reason = this.row.title();
            if (reason == null) return;
            if (reason != this.lastReason) {
                this.lastReason = reason;
                this.reasonLines = split(reason.getFormattedText(), this.tooltipWidth - 8);
            }
            graphics.deferTooltip(this.tooltipRenderer);
        }

        private void renderReason(GuiGraphics graphics) {
            int x = Math.min(this.dim.getLimitX() + 4, TabFrame.this.dim.getLimitX() - this.tooltipWidth);
            int height = this.reasonLines.size() * 12 + 6;
            int y = Math.clamp(this.dim.y() - sidebarOffset.get(), tabSection.y(),
                    Math.max(tabSection.y(), tabSection.getLimitY() - height));
            this.drawRect(graphics, x, y, x + this.tooltipWidth, y + height, 0xF0000000);
            this.drawBorder(graphics, x, y, x + this.tooltipWidth, y + height, DefaultColors.ELEMENT_ACTIVATED);
            for (int i = 0; i < this.reasonLines.size(); i++) {
                this.drawString(graphics, this.reasonLines.get(i), x + 4, y + 3 + i * 12, 0xFFFFFFFF);
            }
        }
    }

    private final class SidebarFrame extends AbstractFrame {
        private final SidebarLayout layout;

        SidebarFrame(Dim2i dim, SidebarLayout layout) {
            super(dim.withHeight(layout.height()), false);
            this.layout = layout;
        }

        @Override
        public void buildFrame() {
            this.children.clear();
            this.drawable.clear();
            this.controlElements.clear();
            int y = this.dim.y();
            for (SidebarRow row : this.layout.rows()) {
                this.children.add(new SidebarButton(new Dim2i(this.dim.x(), y, this.layout.width(), row.label().height()), row));
                y += row.label().height();
            }
            super.buildFrame();
        }
    }

    @Override
    public void buildFrame() {
        this.children.clear();
        this.drawable.clear();
        this.controlElements.clear();
        if (this.selectedTab != null && !this.selectedTab.isAvailable()) this.findSelectedTab();
        this.selectedFrame = this.selectedTab == null ? null : this.selectedTab.getFrameFunction().apply(this.frameSection);
        this.highlightedGroup = this.activeGroup();
        Dim2i sidebar = this.tabSection.withWidth(Math.max(1, this.tabSection.width() - MenuHeaderLayout.PANE_GAP / 2));
        SidebarLayout layout = this.sidebarLayout(Math.max(1, sidebar.width() - MenuHeaderLayout.PANE_GAP / 2));
        if (layout.height() > sidebar.height()) {
            layout = this.sidebarLayout(Math.max(1, sidebar.width() - SIDEBAR_SCROLLBAR_SPACE - MenuHeaderLayout.PANE_GAP / 2));
        }
        Dim2i headingDim = new Dim2i(this.dim.x(), this.dim.y(), layout.width(), MenuHeaderLayout.ROW_HEIGHT);
        int titleWidth = layout.width() - 14;
        String title = "\u00a7lVoxtavium";
        String headingText = this.font.getStringWidth(title) > titleWidth
                ? this.font.trimStringToWidth(title, Math.max(1, titleWidth - this.font.getStringWidth("..."))) + "..." : title;
        int headingX = headingDim.getCenterX() - this.font.getStringWidth(headingText) / 2;
        int headingY = headingDim.getCenterY() - this.font.FONT_HEIGHT / 2;
        TabHeaderWidget heading = new TabHeaderWidget(headingDim,
                ComponentUtil.literal("Voxtavium").setStyle(new Style().setBold(true)), () -> { }) {
            @Override
            protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
                this.drawString(graphics, headingText, headingX, headingY, color);
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                return false;
            }
        };
        heading.setLeftAligned(true);
        this.children.add(heading);
        for (int i = 0; i < HEADER_LINKS.length; i++) {
            HeaderLink link = HEADER_LINKS[i];
            this.children.add(new IconButtonWidget(MenuHeaderLayout.linkBounds(this.dim, i), link.icon,
                    ComponentUtil.translatable(link.tooltipKey), () -> this.openLink.accept(link.url), false));
        }
        this.sidebarFrame = ScrollableFrame.createBuilder().setDimension(sidebar)
                .setFrame(new SidebarFrame(sidebar, layout)).setVerticalScrollBarOffset(this.sidebarOffset).build();
        if (this.selectedCategory != null) {
            int offset = this.sidebarFrame.getVerticalScrollOffset();
            int viewportHeight = this.sidebarFrame.getViewportDimension().height();
            this.sidebarFrame.setVerticalScrollOffset(layout.scrollOffset(offset, viewportHeight));
        }
        this.children.add(this.sidebarFrame);
        if (this.selectedFrame != null) this.children.add(this.selectedFrame);
        super.buildFrame();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (this.selectedTab != null && !this.selectedTab.isAvailable()) this.buildFrame();
        this.highlightedGroup = this.activeGroup();
        super.render(graphics, mouseX, mouseY, delta);
    }

    public static class Builder {
        private final Multimap<String, Tab<?>> tabs = MultimapBuilder.linkedHashKeys().arrayListValues().build();
        private Dim2i dim;
        private int headerHeight;
        private int sidebarWidth;
        private boolean renderOutline;
        private Runnable onSetTab;
        private AtomicReference<OptionIdentifier<Void>> selectedTabId = new AtomicReference<>();
        private AtomicReference<Integer> sidebarOffset = new AtomicReference<>(0);
        private AtomicReference<Integer> contentOffset = new AtomicReference<>(0);
        private Map<OptionIdentifier<Void>, Integer> scrollOffsets = new HashMap<>();
        private Consumer<String> openLink;

        public Builder setDimension(Dim2i dim) { this.dim = dim; return this; }
        public Builder setHeaderHeight(int height) { this.headerHeight = height; return this; }
        public Builder setSidebarWidth(int width) { this.sidebarWidth = width; return this; }
        public Builder shouldRenderOutline(boolean outline) { this.renderOutline = outline; return this; }
        public Builder addTabs(Consumer<Multimap<String, Tab<?>>> tabs) { tabs.accept(this.tabs); return this; }
        public Builder onSetTab(Runnable action) { this.onSetTab = action; return this; }
        public Builder setTabSectionSelectedTab(AtomicReference<OptionIdentifier<Void>> id) { this.selectedTabId = id; return this; }
        public Builder setTabSectionScrollBarOffset(AtomicReference<Integer> offset) { this.sidebarOffset = offset; return this; }
        public Builder setContentScrollBarOffset(AtomicReference<Integer> offset) { this.contentOffset = offset; return this; }
        public Builder setPageScrollOffsets(Map<OptionIdentifier<Void>, Integer> offsets) { this.scrollOffsets = offsets; return this; }
        public Builder setLinkHandler(Consumer<String> openLink) { this.openLink = openLink; return this; }

        public TabFrame build() {
            Validate.notNull(this.dim, "Dimension must be specified");
            Validate.notNull(this.openLink, "Link handler must be specified");
            return new TabFrame(this.dim, this.headerHeight, this.sidebarWidth, this.renderOutline, this.tabs,
                    this.onSetTab, this.selectedTabId, this.sidebarOffset, this.contentOffset, this.scrollOffsets, this.openLink);
        }
    }
}
