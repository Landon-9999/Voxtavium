package org.taumc.celeritas.impl.gui.widgets;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.text.ITextComponent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.taumc.celeritas.impl.gui.CeleritasVideoOptionsScreen;
import org.taumc.celeritas.impl.gui.MenuIcons;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.theme.DefaultColors;
import org.taumc.celeritas.impl.util.Dim2i;

public final class IconButtonWidget extends FlatButtonWidget {
    private final MenuIcons icon;
    private final boolean clickable;
    private final boolean scrollsWithOptions;
    private final List<String> tooltipLines;
    private final int tooltipWidth;
    private final int tooltipHeight;
    private final Consumer<GuiGraphics> tooltipRenderer = this::renderTooltip;

    public IconButtonWidget(Dim2i dim, MenuIcons icon, ITextComponent tooltip,
                            @Nullable Runnable action, boolean scrollsWithOptions) {
        super(dim, tooltip, action);
        this.icon = icon;
        this.clickable = action != null;
        this.scrollsWithOptions = scrollsWithOptions;
        GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        int width = screen == null ? 300 : Math.max(1, Math.min(300, screen.width - 16));
        this.tooltipLines = this.font.listFormattedStringToWidth(tooltip.getFormattedText(), width);
        int widest = 0;
        for (String line : this.tooltipLines) widest = Math.max(widest, this.font.getStringWidth(line));
        this.tooltipWidth = widest + 8;
        this.tooltipHeight = this.tooltipLines.size() * (this.font.FONT_HEIGHT + 2) + 8;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return this.clickable && super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected int getLabelWidth() {
        return 0;
    }

    @Override
    protected void drawLabel(GuiGraphics graphics, int x, int y, int color) {
        this.icon.draw(graphics, this.dim.getCenterX() - MenuIcons.SIZE / 2,
                this.dim.getCenterY() - MenuIcons.SIZE / 2, color);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        if (this.dim.containsCursor(mouseX, mouseY)) graphics.deferTooltip(this.tooltipRenderer);
    }

    private void renderTooltip(GuiGraphics graphics) {
        GuiScreen current = Minecraft.getMinecraft().currentScreen;
        int offset = 0;
        int screenWidth = current == null ? this.dim.getLimitX() + 4 : current.width;
        int bottom = current == null ? this.dim.getLimitY() + this.tooltipHeight + 8 : current.height - 4;
        if (current instanceof CeleritasVideoOptionsScreen screen) {
            if (this.scrollsWithOptions) offset = screen.getOptionScrollOffset();
            bottom = screen.getOptionTooltipBottom();
        }
        int x = Math.clamp(this.dim.getLimitX() - this.tooltipWidth, 4,
                Math.max(4, screenWidth - this.tooltipWidth - 4));
        int y = this.dim.getLimitY() - offset + 4;
        if (y + this.tooltipHeight > bottom) y = this.dim.y() - offset - this.tooltipHeight - 4;
        y = Math.clamp(y, 4, Math.max(4, bottom - this.tooltipHeight));
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT);
        GL11.glPushMatrix();
        GL11.glTranslated(0, 0, 90);
        graphics.disableScissor();
        this.drawRect(graphics, x, y, x + this.tooltipWidth, y + this.tooltipHeight, 0xF0000000);
        this.drawBorder(graphics, x, y, x + this.tooltipWidth, y + this.tooltipHeight, DefaultColors.ELEMENT_ACTIVATED);
        for (int i = 0; i < this.tooltipLines.size(); i++) {
            this.drawString(graphics, this.tooltipLines.get(i), x + 4,
                    y + 4 + i * (this.font.FONT_HEIGHT + 2), 0xFFFFFFFF);
        }
        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }
}
