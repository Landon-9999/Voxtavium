package org.taumc.celeritas.impl.gui.frame.tab;

import net.minecraft.util.text.ITextComponent;
import org.taumc.celeritas.impl.gui.compat.GuiGraphics;
import org.taumc.celeritas.impl.gui.theme.DefaultColors;
import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.util.Dim2i;

public class TabHeaderWidget extends FlatButtonWidget {
    public TabHeaderWidget(Dim2i dim, String modId) {
        this(dim, Tab.idComponent(modId), () -> { });
    }

    public TabHeaderWidget(Dim2i dim, ITextComponent label, Runnable action) {
        super(dim, label, action);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        super.render(graphics, mouseX, mouseY, delta);
        this.drawRect(graphics, this.dim.x(), this.dim.getLimitY() - 1,
                this.dim.getLimitX(), this.dim.getLimitY(), DefaultColors.ELEMENT_ACTIVATED);
    }

    @Override
    protected boolean isHovered(int mouseX, int mouseY) {
        return false;
    }
}
