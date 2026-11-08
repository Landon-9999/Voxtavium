package org.taumc.celeritas.impl.gui.frame;

import java.util.List;
import net.minecraft.client.Minecraft;
import org.taumc.celeritas.CeleritasVintage;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.impl.gui.CeleritasVideoOptionsScreen;
import org.taumc.celeritas.impl.gui.MenuIcons;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.widgets.IconButtonWidget;
import org.taumc.celeritas.impl.util.ComponentUtil;
import org.taumc.celeritas.impl.util.Dim2i;

public final class QuickAccessFrame extends OptionPageFrame {
    private final List<String> emptyLines;

    public QuickAccessFrame(Dim2i dim, OptionPage page) {
        super(dim, false, page, option -> true);
        this.emptyLines = this.controlElements.isEmpty() ? this.font.listFormattedStringToWidth(
                ComponentUtil.translatable("celeritas.options.favorites.empty").getFormattedText(),
                Math.max(1, dim.width() - 12)) : List.of();
        if (this.controlElements.isEmpty()) {
            this.dim = this.dim.withHeight(this.emptyLines.size() * 12 + 12);
        }
    }

    @Override
    public List<GroupAnchor> getGroupAnchors() {
        return List.of();
    }

    @Override
    protected Dim2i addOptionButtons(Option<?> option, Dim2i dim) {
        dim = super.addOptionButtons(option, dim);
        if (Minecraft.getMinecraft().currentScreen instanceof CeleritasVideoOptionsScreen screen) {
            List<Option<?>> options = this.page.getOptions();
            int index = options.indexOf(option);
            for (int direction = -1; direction <= 1; direction += 2) {
                int target = index + direction;
                boolean canMove = target >= 0 && target < options.size() && !CeleritasVintage.options().isReadOnly();
                IconButtonWidget arrow = new IconButtonWidget(
                        new Dim2i(dim.getLimitX() - (direction < 0 ? 36 : 18), dim.y(), 18, dim.height()),
                        direction < 0 ? MenuIcons.ARROW_UP : MenuIcons.ARROW_DOWN,
                        ComponentUtil.translatable("celeritas.options.favorites." + (direction < 0 ? "move_up" : "move_down")),
                        canMove ? () -> screen.moveOptionFavorite(option, options.get(target)) : null, true);
                arrow.setEnabled(canMove);
                this.children.add(arrow);
            }
            return dim.withWidth(Math.max(1, dim.width() - 36));
        }
        return dim;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        if (this.controlElements.isEmpty()) {
            for (int i = 0; i < this.emptyLines.size(); i++) {
                this.drawString(graphics, this.emptyLines.get(i), this.dim.x() + 6,
                        this.dim.y() + 6 + i * 12, 0xFFFFFFFF);
            }
        }
    }
}
