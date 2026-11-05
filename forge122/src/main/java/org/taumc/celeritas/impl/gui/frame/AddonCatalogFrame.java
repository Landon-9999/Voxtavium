package org.taumc.celeritas.impl.gui.frame;

import net.minecraft.util.text.ITextComponent;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.impl.gui.AddonCatalog;
import org.taumc.celeritas.impl.gui.MenuHeaderLayout;
import org.taumc.celeritas.impl.gui.MenuIcons;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.widgets.IconButtonWidget;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.Dim2i;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class AddonCatalogFrame extends AbstractFrame {
    private static final int PADDING = 6;
    private static final int GAP = 4;
    private static final int ACTION_SIZE = 20;
    private final List<AddonCatalog.Entry> entries;
    private final Consumer<OptionPage> configure;
    private final Consumer<String> openUrl;
    private int contentWidth;
    private final List<Dim2i> rows = new ArrayList<>();
    private final List<TextLine> lines = new ArrayList<>();

    public AddonCatalogFrame(Dim2i dim, List<AddonCatalog.Entry> entries,
                             Consumer<OptionPage> configure, Consumer<String> openUrl) {
        super(dim, false);
        this.entries = List.copyOf(entries);
        this.configure = configure;
        this.openUrl = openUrl;
        this.contentWidth = Math.max(1, dim.width());
        this.buildFrame();
        if (this.dim.height() > dim.height()) {
            this.contentWidth = Math.max(1, dim.width() - MenuHeaderLayout.OPTION_SCROLLBAR_SPACE);
            this.buildFrame();
        }
    }

    @Override
    public void buildFrame() {
        this.children.clear();
        this.drawable.clear();
        this.controlElements.clear();
        this.rows.clear();
        this.lines.clear();
        int width = Math.min(this.contentWidth, this.dim.width());
        int padding = Math.min(PADDING, Math.max(0, (width - 1) / 2));
        int textWidth = Math.max(1, width - padding * 2);
        int buttonWidth = Math.min(textWidth, ACTION_SIZE);
        int y = this.dim.y();
        for (AddonCatalog.Entry entry : this.entries) {
            int actionsWidth = actionWidth(entry, buttonWidth);
            boolean inline = textWidth - actionsWidth - GAP >= 120;
            int headingWidth = inline ? textWidth - actionsWidth - GAP : textWidth;
            int top = y;
            int x = this.dim.x() + padding;
            y += PADDING;
            int headingY = y;
            y = this.addText(entry.name(), x, y, headingWidth, 0xFFFFFFFF);
            y = this.addText(entry.status(), x, y, headingWidth, entry.missing() ? 0xFFAAAAAA : 0xFFD0D0D0);
            if (inline) {
                this.addActions(entry, x + textWidth - actionsWidth, headingY, buttonWidth);
                y = Math.max(y, headingY + ACTION_SIZE);
            }
            y += 2;
            y = this.addText(entry.description(), x, y, textWidth, 0xFFAAAAAA);
            if (!inline) {
                y += GAP;
                this.addActions(entry, x + textWidth - actionsWidth, y, buttonWidth);
                y += ACTION_SIZE;
            }
            y += PADDING;
            this.rows.add(new Dim2i(this.dim.x(), top, width, y - top));
            y += GAP;
        }
        this.dim = this.dim.withHeight(Math.max(0, y - this.dim.y() - (this.entries.isEmpty() ? 0 : GAP)));
        super.buildFrame();
    }

    private static int actionWidth(AddonCatalog.Entry entry, int buttonWidth) {
        int count = 1 + (entry.page() == null ? 0 : 1) + (entry.curseForgeUrl() == null ? 0 : 1);
        return count * buttonWidth + (count - 1) * GAP;
    }

    private static MenuIcons projectIcon(AddonCatalog.Entry entry) {
        return entry.missing() ? MenuIcons.DOWNLOAD : MenuIcons.INFO;
    }

    private void addActions(AddonCatalog.Entry entry, int x, int y, int buttonWidth) {
        if (entry.page() != null) {
            this.children.add(new IconButtonWidget(new Dim2i(x, y, buttonWidth, ACTION_SIZE), MenuIcons.SETTINGS,
                    ComponentUtil.translatable("celeritas.options.addons.configure"),
                    () -> this.configure.accept(entry.page()), true));
            x += buttonWidth + GAP;
        }
        if (entry.curseForgeUrl() != null) {
            this.children.add(new IconButtonWidget(new Dim2i(x, y, buttonWidth, ACTION_SIZE), projectIcon(entry),
                    ComponentUtil.translatable("celeritas.options.addons.curseforge"),
                    () -> this.openUrl.accept(entry.curseForgeUrl()), true));
            x += buttonWidth + GAP;
        }
        ITextComponent tooltip = ComponentUtil.translatable("celeritas.options.addons.performance_impact",
                        entry.impact().getLocalizedName())
                .appendText("\n")
                .appendSibling(ComponentUtil.translatable("celeritas.options.addons." + entry.id() + ".performance_impact"));
        IconButtonWidget indicator = new IconButtonWidget(new Dim2i(x, y, buttonWidth, ACTION_SIZE),
                MenuIcons.SPEED_FAST, tooltip, null, true);
        FlatButtonWidget.Style style = FlatButtonWidget.Style.defaults();
        style.bgDefault = 0;
        style.textDefault = switch (entry.impact()) {
            case LOW -> 0xFF55FF55;
            case MEDIUM -> 0xFFFFFF55;
            case HIGH -> 0xFFFFAA00;
            case VARIES -> 0xFFFFFFFF;
        };
        indicator.setStyle(style);
        this.children.add(indicator);
    }

    private int addText(ITextComponent text, int x, int y, int width, int color) {
        for (String line : wrap(text, width)) {
            this.lines.add(new TextLine(line, x, y, color));
            y += this.font.FONT_HEIGHT + 2;
        }
        return y;
    }

    private static List<String> wrap(ITextComponent text, int width) {
        return split(text, Math.max(16, width));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        for (Dim2i row : this.rows) {
            this.drawRect(graphics, row.x(), row.y(), row.getLimitX(), row.getLimitY(), 0x90000000);
        }
        for (TextLine line : this.lines) {
            this.drawString(graphics, line.text(), line.x(), line.y(), line.color());
        }
        super.render(graphics, mouseX, mouseY, delta);
    }

    private record TextLine(String text, int x, int y, int color) {
    }

}
