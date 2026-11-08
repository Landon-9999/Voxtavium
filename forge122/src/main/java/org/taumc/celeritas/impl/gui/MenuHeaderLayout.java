package org.taumc.celeritas.impl.gui;

import org.taumc.celeritas.impl.util.Dim2i;

public final class MenuHeaderLayout {
    public static final int ROW_HEIGHT = 20;
    public static final int GAP = 6;
    public static final int HEIGHT = ROW_HEIGHT + GAP;
    public static final int PANE_GAP = 8;
    public static final int OPTION_SCROLLBAR_SPACE = PANE_GAP + 10;
    public static final int LINK_WIDTH = ROW_HEIGHT;
    private static final int LINK_GAP = 2;
    private static final int LINK_COUNT = 3;
    private static final int PADDING = 6;
    private static final int ICON_GAP = 4;

    private MenuHeaderLayout() {
    }

    public static int sidebarWidth(int frameWidth, int configuredWidth, int minimumWidth) {
        int width = configuredWidth > 0 ? configuredWidth : Math.clamp(frameWidth * 27 / 100, 100, 160);
        return Math.min(Math.max(width, minimumWidth), Math.max(80, frameWidth - 160));
    }

    public static Dim2i searchBounds(Dim2i frame, Dim2i pane) {
        return new Dim2i(pane.x(), frame.y(),
                Math.max(1, pane.width() - LINK_COUNT * (LINK_WIDTH + LINK_GAP)), ROW_HEIGHT);
    }

    public static Dim2i linkBounds(Dim2i frame, int index) {
        return new Dim2i(frame.getLimitX() - (LINK_COUNT - index) * LINK_WIDTH
                - (LINK_COUNT - index - 1) * LINK_GAP, frame.y(), LINK_WIDTH, ROW_HEIGHT);
    }

    public static int sectionTextInset() {
        return PADDING;
    }

    public static int sectionTextWidth(int width, boolean help) {
        int rightInset = PADDING + (help ? MenuIcons.SIZE + ICON_GAP : 0);
        return Math.max(1, width - sectionTextInset() - rightInset - OPTION_SCROLLBAR_SPACE);
    }

    public static Dim2i sectionHelp(Dim2i header) {
        return new Dim2i(header.getLimitX() - PADDING - MenuIcons.SIZE - 2,
                header.getCenterY() - 8, 16, 16);
    }
}
