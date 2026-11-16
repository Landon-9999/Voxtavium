package org.taumc.celeritas.impl.gui.frame;

import com.google.common.collect.UnmodifiableIterator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

import net.minecraft.client.Minecraft;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.Style;
import net.minecraft.util.text.TextFormatting;
import org.apache.commons.lang3.Validate;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.control.Control;
import org.taumc.celeritas.api.options.control.ControlElement;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.api.options.structure.OptionImpact;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.theme.DefaultColors;
import org.taumc.celeritas.impl.gui.CeleritasVideoOptionsScreen;
import org.taumc.celeritas.impl.gui.OptionGroupNames;
import org.taumc.celeritas.impl.gui.MenuIcons;
import org.taumc.celeritas.impl.gui.MenuHeaderLayout;
import org.taumc.celeritas.impl.gui.frame.tab.TabHeaderWidget;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.gui.widgets.AbstractWidget;
import org.taumc.celeritas.impl.gui.widgets.IconButtonWidget;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.util.Dim2i;
import org.taumc.celeritas.impl.util.PlatformUtil;

public class OptionPageFrame extends AbstractFrame {
    protected final OptionPage page;
    private final List<OptionGroup> orderedGroups;
    private final Map<OptionGroup, List<Option<?>>> searchOptions;
    private long lastTime = 0L;
    private ControlElement<?> lastHoveredElement = null;
    private final Consumer<GuiGraphics> tooltipRenderer = this::renderOptionTooltip;
    protected final Predicate<Option<?>> optionFilter;
    private Option<?> sourceOption;
    private int sourceWidth;
    private List<String> sourceLines = List.of();
    private final ArrayList<GroupAnchor> groupAnchors = new ArrayList<>();
    private final List<GroupAnchor> groupAnchorView = Collections.unmodifiableList(this.groupAnchors);
    private final Map<OptionGroup, HeaderText> headerText = new HashMap<>();
    private boolean headerHelpHovered;

    public record GroupAnchor(OptionGroup group, int offset) {
    }

    private record HeaderText(ITextComponent title, ITextComponent tooltip, List<String> lines) {
    }

    public List<GroupAnchor> getGroupAnchors() {
        return this.groupAnchorView;
    }

    public static OptionGroup activeGroup(List<GroupAnchor> anchors, int offset, int viewportHeight, int contentHeight) {
        if (anchors.isEmpty()) return null;
        if (contentHeight > viewportHeight && offset >= contentHeight - viewportHeight) {
            return anchors.get(anchors.size() - 1).group();
        }
        OptionGroup active = anchors.get(0).group();
        for (GroupAnchor anchor : anchors) {
            if (anchor.offset() > offset) break;
            active = anchor.group();
        }
        return active;
    }

    public OptionPageFrame(Dim2i dim, boolean renderOutline, OptionPage page, Predicate<Option<?>> optionFilter) {
        super(dim, renderOutline);
        this.page = page;
        this.optionFilter = optionFilter;
        Comparator<Option<?>> order = Minecraft.getMinecraft().currentScreen instanceof CeleritasVideoOptionsScreen screen
                ? screen.getSearchOrder() : null;
        if (order == null) {
            this.orderedGroups = page.getGroups();
            this.searchOptions = null;
        } else {
            this.searchOptions = new HashMap<>();
            for (OptionGroup group : page.getGroups()) {
                this.searchOptions.put(group, group.getOptions().stream().filter(optionFilter).sorted(order).toList());
            }
            this.orderedGroups = page.getGroups().stream()
                    .filter(group -> !this.searchOptions.get(group).isEmpty())
                    .sorted((left, right) -> order.compare(this.searchOptions.get(left).get(0), this.searchOptions.get(right).get(0)))
                    .toList();
        }
        this.setupFrame();
        this.buildFrame();
    }

    public static Builder createBuilder() {
        return new Builder();
    }

    protected int getGroupHeaderHeight(OptionGroup group) {
        if (group.getId().equals(OptionGroup.DEFAULT_ID)) return 0;
        HeaderText header = this.headerText.get(group);
        if (header == null) {
            ITextComponent title = OptionGroupNames.title(group);
            ITextComponent tooltip = OptionGroupNames.tooltip(group);
            List<String> lines = split(TextFormatting.BOLD + title.getFormattedText(),
                    MenuHeaderLayout.sectionTextWidth(this.dim.width(), tooltip != null));
            header = new HeaderText(title, tooltip, lines);
            this.headerText.put(group, header);
        }
        return Math.max(20, header.lines().size() * this.font.FONT_HEIGHT + 10);
    }

    protected AbstractWidget createGroupHeader(OptionGroup group, Dim2i dim) {
        HeaderText text = this.headerText.get(group);
        IconButtonWidget help = text.tooltip() == null ? null : new IconButtonWidget(
                MenuHeaderLayout.sectionHelp(dim), MenuIcons.INFO, text.tooltip(), null, true);
        if (help != null) {
            FlatButtonWidget.Style style = FlatButtonWidget.Style.defaults();
            style.bgDefault = 0;
            help.setStyle(style);
        }
        TabHeaderWidget header = new TabHeaderWidget(dim, text.title(), () -> { }) {
            @Override
            protected int getLeftAlignedTextOffset() {
                return MenuHeaderLayout.sectionTextInset();
            }

            @Override
            protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
                List<String> lines = text.lines();
                int top = dim.getCenterY() - lines.size() * this.font.FONT_HEIGHT / 2;
                for (int i = 0; i < lines.size(); i++) {
                    this.drawString(graphics, lines.get(i), x, top + i * this.font.FONT_HEIGHT, color);
                }
            }

            @Override
            public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                super.render(graphics, mouseX, mouseY, delta);
                if (help != null) {
                    help.render(graphics, mouseX, mouseY, delta);
                    if (help.getDimensions().containsCursor(mouseX, mouseY)) headerHelpHovered = true;
                }
            }

            @Override
            public boolean mouseClicked(double mouseX, double mouseY, int button) {
                return false;
            }
        };
        header.setLeftAligned(true);
        return header;
    }

    public void setupFrame() {
        this.children.clear();
        this.drawable.clear();
        this.controlElements.clear();

        int y = 0;
        for (OptionGroup group : this.orderedGroups) {
            int visibleOptionCount = this.searchOptions == null
                    ? (int) group.getOptions().stream().filter(optionFilter::test).count() : this.searchOptions.get(group).size();
            if (visibleOptionCount == 0) continue;
            if (y > 0) y += 4;
            y += this.getGroupHeaderHeight(group) + visibleOptionCount * 18;
        }

        this.dim = this.dim.withHeight(y);
    }

    @Override
    public void buildFrame() {
        if (this.page == null) return;

        this.children.clear();
        this.drawable.clear();
        this.controlElements.clear();
        this.groupAnchors.clear();

        int y = 0;
        for (OptionGroup group : this.orderedGroups) {
            boolean needPadding = false;
            // Add each option's control element
            for (Option<?> option : this.searchOptions == null ? group.getOptions() : this.searchOptions.get(group)) {
                if (this.searchOptions == null && !optionFilter.test(option)) {
                    continue;
                }
                if (!needPadding) {
                    if (y > 0) y += 4;
                    this.groupAnchors.add(new GroupAnchor(group, y));
                    int headerHeight = this.getGroupHeaderHeight(group);
                    if (headerHeight > 0) {
                        this.children.add(this.createGroupHeader(group,
                                new Dim2i(0, y, this.dim.width(), headerHeight).withParentOffset(this.dim)));
                        y += headerHeight;
                    }
                }
                Control<?> control = option.getControl();
                Dim2i dim = this.addOptionButtons(option,
                        new Dim2i(0, y, this.dim.width(), 18).withParentOffset(this.dim));
                ControlElement<?> element = control.createElement(dim);
                this.children.add(element);

                // Move down to the next option
                y += 18;
                needPadding = true;
            }

        }

        super.buildFrame();
    }

    protected Dim2i addOptionButtons(Option<?> option, Dim2i dim) {
        if (Minecraft.getMinecraft().currentScreen instanceof CeleritasVideoOptionsScreen screen
                && screen.canFavoriteOption(option)) {
            boolean pinned = screen.isOptionFavorite(option);
            IconButtonWidget star = new IconButtonWidget(
                    new Dim2i(dim.getLimitX() - 18, dim.y(), 18, dim.height()),
                    pinned ? MenuIcons.STAR_FILLED : MenuIcons.STAR,
                    ComponentUtil.translatable("celeritas.options.favorites." + (pinned ? "unpin" : "pin")),
                    () -> screen.toggleOptionFavorite(option), true);
            FlatButtonWidget.Style style = FlatButtonWidget.Style.defaults();
            if (pinned) style.textDefault = 0xFFFFD966;
            star.setStyle(style);
            star.setEnabled(!org.taumc.celeritas.CeleritasVintage.options().isReadOnly());
            this.children.add(star);
            return dim.withWidth(Math.max(1, dim.width() - 18));
        }
        return dim;
    }

    public void render(GuiGraphics drawContext, int mouseX, int mouseY, float delta) {
        ControlElement<?> hoveredElement = this.controlElements.stream()
                .filter(ControlElement::isHovered)
                .findFirst()
                .orElse(this.controlElements.stream()
                        .filter(ControlElement::isFocused)
                        .findFirst()
                        .orElse(null));
        this.headerHelpHovered = false;
        super.render(drawContext, mouseX, mouseY, delta);
        if (this.headerHelpHovered) {
            this.lastTime = 0;
            this.lastHoveredElement = null;
            return;
        }
        if (hoveredElement != null && this.lastHoveredElement == hoveredElement &&
                ((this.dim.containsCursor(mouseX, mouseY) && hoveredElement.isHovered() && hoveredElement.isMouseOver(mouseX, mouseY))
                        || hoveredElement.isFocused())) {
            if (this.lastTime == 0) {
                this.lastTime = System.currentTimeMillis();
            }
            drawContext.deferTooltip(this.tooltipRenderer);
        } else {
            this.lastTime = 0;
            this.lastHoveredElement = hoveredElement;
        }
    }

    protected ITextComponent getSearchSourceTooltip(Option<?> option) {
        OptionIdentifier<?> id = option.getId();
        if (!OptionIdentifier.isPresent(id) || "minecraft".equals(id.getModId()) || "celeritas".equals(id.getModId())) {
            return null;
        }
        return ComponentUtil.translatable("celeritas.options.added_by_mod_string", ComponentUtil.literal(PlatformUtil.getModName(id.getModId())).setStyle((new Style()).setColor(TextFormatting.WHITE).setColor(TextFormatting.GRAY)));
    }

    private void renderOptionTooltip(GuiGraphics drawContext) {
        if (this.lastTime + 500 > System.currentTimeMillis()) return;
        ControlElement<?> element = this.lastHoveredElement;

        Dim2i dim = element.getDimensions();

        int textPadding = 3;
        int boxPadding = 3;

        int boxWidth = dim.width();
        int contentWidth = Math.max(1, boxWidth - textPadding * 2);

        int boxY = dim.getLimitY();
        int boxX = dim.x();

        Option<?> option = element.getOption();
        ITextComponent description = option.getTooltip();
        ITextComponent warning = element.getWarning();
        OptionImpact impact = option.getImpact();
        if (this.searchOptions != null && (this.sourceOption != option || this.sourceWidth != contentWidth)) {
            ITextComponent source = this.getSearchSourceTooltip(option);
            this.sourceLines = source == null ? List.of() : split(source.getFormattedText(), contentWidth);
            this.sourceOption = option;
            this.sourceWidth = contentWidth;
        }
        // Voxtavium additions: LGPL-3.0-only.
        boolean hasDescription = !description.getUnformattedText().isBlank();
        if (!hasDescription && warning == null && impact == null && this.sourceLines.isEmpty()) return;
        ArrayList<String> tooltip = new ArrayList<>();
        if (hasDescription) tooltip.addAll(split(description.getFormattedText(), contentWidth));
        if (warning != null) tooltip.addAll(split(warning.getFormattedText(), contentWidth));
        if (impact != null) {
            ITextComponent impactString = ComponentUtil.translatable("sodium.options.performance_impact_string", impact.getLocalizedName()).setStyle((new Style()).setColor(TextFormatting.GRAY));
            tooltip.addAll(split(impactString.getFormattedText(), contentWidth));
        }

        for (int i = 0; i < this.sourceLines.size(); i++) tooltip.add(this.sourceLines.get(i));

        int boxHeight = tooltip.size() * 12 + boxPadding;
        int offset = 0;
        int boxYCutoff = this.dim.getLimitY();
        if (Minecraft.getMinecraft().currentScreen instanceof CeleritasVideoOptionsScreen screen) {
            offset = screen.getOptionScrollOffset();
            boxYCutoff = screen.getOptionTooltipBottom();
        }
        boxY -= offset;
        if (boxY + boxHeight > boxYCutoff) {
            boxY -= boxHeight + dim.height();
        }
        boxY = Math.clamp(boxY, 4, Math.max(4, boxYCutoff - boxHeight)) + offset;

        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
        drawContext.disableScissor();

        GL11.glPushMatrix();
        GL11.glTranslated(0.0F, -offset, 90.0F);
        this.drawRect(drawContext, boxX, boxY, boxX + boxWidth, boxY + boxHeight, 0xE0000000);
        this.drawBorder(drawContext, boxX, boxY, boxX + boxWidth, boxY + boxHeight, DefaultColors.ELEMENT_ACTIVATED);

        for (int i = 0; i < tooltip.size(); ++i) {
            drawContext.drawString(Minecraft.getMinecraft().fontRenderer, tooltip.get(i), boxX + textPadding, boxY + textPadding + i * 12, -1, true);
        }

        GL11.glPopMatrix();
        GL11.glPopAttrib();

    }

    public static class Builder {
        private Dim2i dim;
        private boolean renderOutline;
        private OptionPage page;
        private Predicate<Option<?>> optionFilter = o -> true;

        public Builder setDimension(Dim2i dim) {
            this.dim = dim;
            return this;
        }

        public Builder shouldRenderOutline(boolean renderOutline) {
            this.renderOutline = renderOutline;
            return this;
        }

        public Builder setOptionPage(OptionPage page) {
            this.page = page;
            return this;
        }

        public Builder setOptionFilter(Predicate<Option<?>> optionFilter) {
            this.optionFilter = optionFilter;
            return this;
        }

        public OptionPageFrame build() {
            Validate.notNull(this.dim, "Dimension must be specified");
            Validate.notNull(this.page, "Option Page must be specified");
            return new OptionPageFrame(this.dim, this.renderOutline, this.page, this.optionFilter);
        }
    }
}
