package com.liskovsoft.leankeyboard.ime;

/** Geometry only: preserve the measured keyboard height and never inflate the IME. */
final class ClipboardPanelLayout {
    private ClipboardPanelLayout() {}

    static int panelHeight(int measuredRootHeight, int paddingTop, int paddingBottom) {
        return Math.max(0, measuredRootHeight - Math.max(0, paddingTop) - Math.max(0, paddingBottom));
    }

    static int gridColumns(int width, int minTileWidth) {
        return Math.max(1, Math.min(5, width / Math.max(1, minTileWidth)));
    }

    static int gridRows(int height, int fixedChrome, int minimumTileHeight) {
        return Math.max(1, Math.min(2, Math.max(0, height - fixedChrome) /
                Math.max(1, minimumTileHeight)));
    }
}
