package org.taumc.celeritas.impl.gui.frame.tab;

import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.Multimap;
import com.google.common.collect.MultimapBuilder;
import net.minecraft.util.text.ITextComponent;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.widgets.AbstractWidget;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.gui.theme.DefaultColors;
import org.taumc.celeritas.impl.util.Dim2i;
import org.apache.commons.lang3.Validate;
import org.taumc.celeritas.impl.gui.frame.AbstractFrame;
import org.taumc.celeritas.impl.gui.frame.ScrollableFrame;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;

public class TabFrame extends AbstractFrame {
    private static final int TAB_OPTION_INDENT = 5;
    private static final FlatButtonWidget.Style TAB_BUTTON_STYLE = FlatButtonWidget.Style.defaults();

    static {
        TAB_BUTTON_STYLE.textDisabled = 0xFF777777;
        TAB_BUTTON_STYLE.bgDisabled = 0x50000000;
    }

    private final Dim2i tabSection;
    private final Dim2i frameSection;
    private final Multimap<String, Tab<?>> tabs;
    private final Runnable onSetTab;
    private final AtomicReference<ITextComponent> tabSectionSelectedTab;
    private final AtomicReference<Integer> tabSectionScrollBarOffset;
    private Tab<?> selectedTab;
    private AbstractFrame selectedFrame;
    private final Dim2i tabSectionInner;
    private ScrollableFrame sidebarFrame;

    public TabFrame(Dim2i dim, int headerHeight, int sidebarWidth, boolean renderOutline, Multimap<String, Tab<?>> tabs, Runnable onSetTab, AtomicReference<ITextComponent> tabSectionSelectedTab, AtomicReference<Integer> tabSectionScrollBarOffset) {
        super(headerHeight == 0 ? dim : new Dim2i(dim.x(), dim.y() - headerHeight, dim.width(), dim.height() + headerHeight), renderOutline);
        this.tabs = ImmutableListMultimap.copyOf(tabs);
        int tabSectionY = (this.tabs.size() + this.tabs.keySet().size()) * 18;
        int width = sidebarWidth;
        if (width <= 0) {
            Optional<Integer> result = Stream.concat(
                    tabs.keys().stream().map(id -> this.getStringWidth(Tab.idComponent(id)) + 10),
                    tabs.values().stream().map(tab -> this.getStringWidth(tab.title()) + TAB_OPTION_INDENT)
            ).max(Integer::compareTo);
            width = result.map(integer -> integer + 24).orElseGet(() -> (int) (this.dim.width() * 0.35D));
        }
        this.tabSection = new Dim2i(this.dim.x(), this.dim.y(), width, this.dim.height());
        this.tabSectionInner = tabSectionY > this.dim.height() ? this.tabSection.withHeight(tabSectionY) : this.tabSection;
        this.frameSection = new Dim2i(this.tabSection.getLimitX(), dim.y(), dim.width() - this.tabSection.width(), dim.height());

        this.onSetTab = onSetTab;
        this.tabSectionSelectedTab = tabSectionSelectedTab;
        this.tabSectionScrollBarOffset = tabSectionScrollBarOffset;

        if (this.tabSectionSelectedTab.get() != null) {
            this.selectedTab = this.tabs.values().stream().filter(tab -> tab.title().getFormattedText().equals(this.tabSectionSelectedTab.get().getFormattedText())).findAny().orElse(null);
        }

        this.buildFrame();

        // Let's build each frame, future note for anyone: do not move this line.
        this.tabs.values().stream().filter(tab -> this.selectedTab != tab).forEach(tab -> tab.getFrameFunction().apply(this.frameSection));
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

    public void setTab(Tab<?> tab) {
        if (!tab.isAvailable()) return;
        this.selectedTab = tab;
        this.tabSectionSelectedTab.set(this.selectedTab.title());
        if (this.onSetTab != null) {
            this.onSetTab.run();
        }
        this.buildFrame();
    }

    class TabSidebarFrame extends AbstractFrame {
        TabSidebarFrame(Dim2i dim) {
            super(dim, false);
        }

        @Override
        public void buildFrame() {
            this.children.clear();
            this.drawable.clear();
            this.controlElements.clear();

            rebuildTabs();

            super.buildFrame();
        }

        private void rebuildTabs() {
            int offsetY = 0;
            int width = tabSection.width() - 4;
            int height = 18;

            for (var modEntry : tabs.asMap().entrySet()) {
                // Add a "button" as the header
                Dim2i modHeaderDim = new Dim2i(0, offsetY, width, height).withParentOffset(tabSection);
                offsetY += height;
                TabHeaderWidget headerButton = new TabHeaderWidget(modHeaderDim, modEntry.getKey());
                headerButton.setLeftAligned(true);
                this.children.add(headerButton);

                for (Tab<?> tab : modEntry.getValue()) {
                    // Add the button for the mod itself
                    Dim2i tabDim = new Dim2i(0, offsetY, width, height).withParentOffset(tabSection);

                    FlatButtonWidget button = new FlatButtonWidget(tabDim, tab.title(), () -> {
                        if (tab.onSelectFunction().get()) {
                            TabFrame.this.setTab(tab);
                        }
                    }) {
                        private ITextComponent lastReason;
                        private List<String> reasonLines = List.of();
                        private final int tooltipWidth = Math.min(240, TabFrame.this.dim.width() - 12);
                        private final Consumer<GuiGraphics> tooltipRenderer = this::renderUnavailableReason;

                        @Override
                        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                            boolean available = tab.isAvailable();
                            this.setEnabled(available);
                            super.render(graphics, mouseX, mouseY, delta);
                            if (!available && this.isHovered(mouseX, mouseY)) {
                                ITextComponent reason = tab.unavailableReason().get();
                                if (reason != this.lastReason) {
                                    this.lastReason = reason;
                                    this.reasonLines = reason == null ? List.of()
                                            : this.font.listFormattedStringToWidth(reason.getFormattedText(), Math.max(1, this.tooltipWidth - 8));
                                }
                                if (!this.reasonLines.isEmpty()) graphics.deferTooltip(this.tooltipRenderer);
                            }
                        }
                        private void renderUnavailableReason(GuiGraphics graphics) {
                            int x = Math.min(this.dim.getLimitX() + 4, TabFrame.this.dim.getLimitX() - this.tooltipWidth);
                            int height = this.reasonLines.size() * 12 + 6;
                            int y = Math.clamp(this.dim.y() - tabSectionScrollBarOffset.get(),
                                    TabFrame.this.dim.y(), Math.max(TabFrame.this.dim.y(), TabFrame.this.dim.getLimitY() - height));
                            this.drawRect(graphics, x, y, x + this.tooltipWidth, y + height, 0xF0000000);
                            this.drawBorder(graphics, x, y, x + this.tooltipWidth, y + height, DefaultColors.ELEMENT_ACTIVATED);
                            for (int i = 0; i < this.reasonLines.size(); i++) {
                                this.drawString(graphics, this.reasonLines.get(i), x + 4, y + 3 + i * 12, 0xFFFFFFFF);
                            }
                        }


                        @Override
                        protected int getLeftAlignedTextOffset() {
                            return TAB_OPTION_INDENT + super.getLeftAlignedTextOffset();
                        }
                    };

                    button.setStyle(TAB_BUTTON_STYLE);
                    button.setEnabled(tab.isAvailable());
                    button.setSelected(TabFrame.this.selectedTab == tab);
                    button.setLeftAligned(true);
                    this.children.add(button);

                    offsetY += height;
                }
            }
        }
    }

    @Override
    public void buildFrame() {
        this.children.clear();
        this.drawable.clear();
        this.controlElements.clear();
        this.selectedFrame = null;

        if (this.selectedTab == null || !this.selectedTab.isAvailable()) {
            this.selectedTab = null;
            for (Tab<?> tab : this.tabs.values()) {
                if (tab.isAvailable()) {
                    this.selectedTab = tab;
                    this.tabSectionSelectedTab.set(tab.title());
                    break;
                }
            }
        }

        this.sidebarFrame = ScrollableFrame.createBuilder()
                .setDimension(this.tabSection)
                .setFrame(new TabSidebarFrame(this.tabSectionInner))
                .setVerticalScrollBarOffset(this.tabSectionScrollBarOffset)
                .build();

        this.children.add(this.sidebarFrame);

        this.rebuildTabFrame();

        super.buildFrame();
    }

    private void rebuildTabFrame() {
        if (this.selectedTab == null) return;
        AbstractFrame frame = this.selectedTab.getFrameFunction().apply(this.frameSection);
        if (frame != null) {
            this.selectedFrame = frame;
            frame.buildFrame();
            this.children.add(frame);
        }
    }

    @Override
    public void render(GuiGraphics drawContext, int mouseX, int mouseY, float delta) {
        if (this.selectedTab != null && !this.selectedTab.isAvailable()) this.buildFrame();
        for (AbstractWidget widget : this.children) {
            if (widget != this.selectedFrame) {
                widget.render(drawContext, mouseX, mouseY, delta);
            }
        }
        if (this.selectedFrame != null) {
            this.selectedFrame.render(drawContext, mouseX, mouseY, delta);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (this.selectedTab != null && !this.selectedTab.isAvailable()) this.buildFrame();
        return (this.dim.containsCursor(mouseX, mouseY) && super.mouseClicked(mouseX, mouseY, button));
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount) {
        return super.mouseScrolled(mouseX, mouseY, verticalAmount);
    }

    public static class Builder {
        private final Multimap<String, Tab<?>> functions = MultimapBuilder.linkedHashKeys().arrayListValues().build();
        private Dim2i dim;
        private int headerHeight;
        private int sidebarWidth;
        private boolean renderOutline;
        private Runnable onSetTab;
        private AtomicReference<ITextComponent> tabSectionSelectedTab = new AtomicReference<>(null);
        private AtomicReference<Integer> tabSectionScrollBarOffset = new AtomicReference<>(0);

        public Builder setDimension(Dim2i dim) {
            this.dim = dim;
            return this;
        }

        public Builder setHeaderHeight(int headerHeight) {
            this.headerHeight = headerHeight;
            return this;
        }
        public Builder setSidebarWidth(int sidebarWidth) {
            this.sidebarWidth = sidebarWidth;
            return this;
        }


        public Builder shouldRenderOutline(boolean renderOutline) {
            this.renderOutline = renderOutline;
            return this;
        }

        public Builder addTabs(Consumer<Multimap<String, Tab<?>>> tabs) {
            tabs.accept(this.functions);
            return this;
        }

        public Builder onSetTab(Runnable onSetTab) {
            this.onSetTab = onSetTab;
            return this;
        }

        public Builder setTabSectionSelectedTab(AtomicReference<ITextComponent> tabSectionSelectedTab) {
            this.tabSectionSelectedTab = tabSectionSelectedTab;
            return this;
        }

        public Builder setTabSectionScrollBarOffset(AtomicReference<Integer> tabSectionScrollBarOffset) {
            this.tabSectionScrollBarOffset = tabSectionScrollBarOffset;
            return this;
        }

        public TabFrame build() {
            Validate.notNull(this.dim, "Dimension must be specified");

            return new TabFrame(this.dim, this.headerHeight, this.sidebarWidth, this.renderOutline, this.functions, this.onSetTab, this.tabSectionSelectedTab, this.tabSectionScrollBarOffset);
        }
    }
}