/* SPDX-License-Identifier: LGPL-3.0-only */
package org.taumc.celeritas.impl.gui.widgets;

import org.taumc.celeritas.impl.gui.compat.GuiGraphics;

public final class WarningIcon {
    public static final int SIZE = 9;
    public static final int COLOR = 0xFFFFAA00;

    private WarningIcon() { }

    public static void draw(GuiGraphics graphics, int x, int y) {
        for (int row = 0; row < SIZE; row++) {
            int halfWidth = (row + 1) / 2;
            graphics.fill(x + 4 - halfWidth, y + row, x + 5 + halfWidth, y + row + 1, COLOR);
        }
        graphics.fill(x + 4, y + 2, x + 5, y + 5, 0xFF302000);
        graphics.fill(x + 4, y + 6, x + 5, y + 7, 0xFF302000);
    }
}
