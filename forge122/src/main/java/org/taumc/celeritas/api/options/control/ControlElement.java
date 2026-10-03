package org.taumc.celeritas.api.options.control;

import net.minecraft.client.Minecraft;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextFormatting;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.impl.gui.CeleritasVideoOptionsScreen;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.widgets.AbstractWidget;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget.Style;
import org.taumc.celeritas.impl.gui.widgets.WarningIcon;
import org.taumc.celeritas.impl.util.Dim2i;

public class ControlElement<T> extends AbstractWidget implements OptionControlElement<T> {
    protected final Option<T> option;

    protected final Dim2i dim;

    private final @NotNull FlatButtonWidget.Style style = FlatButtonWidget.Style.defaults();

    public ControlElement(Option<T> option, Dim2i dim) {
        this.option = option;
        this.dim = dim;
    }

    @Override
    public void render(GuiGraphics drawContext, int mouseX, int mouseY, float delta) {
        this.hovered = this.dim.containsCursor(mouseX, mouseY);
        String name = this.option.getName().getFormattedText();
        String label;
        ITextComponent warning = this.getWarning();
        int labelOffset = 6 + (warning == null ? 0 : WarningIcon.SIZE + 4);

        int labelWidth = Math.max(0, this.dim.width() - this.getControlWidth() - labelOffset - 6);
        int suffixWidth = this.option.hasChanged() ? this.font.getStringWidth(" *") : 0;
        int availableWidth = Math.max(0, labelWidth - suffixWidth);
        if (this.font.getStringWidth(name) > availableWidth) {
            int ellipsisWidth = this.font.getStringWidth("...");
            name = availableWidth < ellipsisWidth ? this.font.trimStringToWidth(name, availableWidth)
                    : this.font.trimStringToWidth(name, availableWidth - ellipsisWidth) + "...";
        }

        if (this.option.isAvailable()) {
            if (this.option.hasChanged()) {
                label = (warning == null ? "" : TextFormatting.GOLD.toString()) + TextFormatting.ITALIC + name + " *";
            } else {
                label = (warning == null ? TextFormatting.WHITE : TextFormatting.GOLD) + name;
            }
        } else {
            label = String.valueOf(TextFormatting.GRAY) + TextFormatting.STRIKETHROUGH + name;
        }


        this.drawRect(drawContext, this.dim.x(), this.dim.y(), this.dim.getLimitX(), this.dim.getLimitY(), this.hovered ? this.style.bgHovered : this.style.bgDefault);
        if (warning != null) WarningIcon.draw(drawContext, this.dim.x() + 6, this.dim.y() + (this.dim.height() - WarningIcon.SIZE) / 2);
        this.drawString(drawContext, label, this.dim.x() + labelOffset, this.dim.getCenterY() - 4, this.style.textDefault);
        if (this.isFocused()) {
            this.drawBorder(drawContext, this.dim.x(), this.dim.y(), this.dim.getLimitX(), this.dim.getLimitY(), -1);
        }

    }

    /* Voxtavium additions: LGPL-3.0-only. */
    protected int getControlWidth() {
        return this.option.getControl().getMaxWidth();
    }

    public Option<T> getOption() {
        return this.option;
    }

    public @Nullable ITextComponent getWarning() {
        return Minecraft.getMinecraft().currentScreen instanceof CeleritasVideoOptionsScreen screen
                ? screen.getOptionWarning(this.option) : null;
    }

    public Dim2i getDimensions() {
        return this.dim;
    }

    @Override
    public boolean isMouseOver(double x, double y) {
        return this.dim.containsCursor(x, y);
    }
}
