package org.taumc.celeritas.impl.gui.frame.tab;

import org.taumc.celeritas.impl.gui.widgets.FlatButtonWidget;
import org.taumc.celeritas.impl.util.Dim2i;

public class TabHeaderWidget extends FlatButtonWidget {
    public TabHeaderWidget(Dim2i dim, String modId) {
        super(dim, Tab.idComponent(modId), () -> {
        });
    }

    @Override
    protected boolean isHovered(int mouseX, int mouseY) {
        return false;
    }
}
