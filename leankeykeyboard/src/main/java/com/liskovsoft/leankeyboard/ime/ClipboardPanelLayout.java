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
    // LinearLayout distributes remainder pixels between rows; floor is safe for text sizing.
    static int minimumGridRowHeight(int height, int header, int top, int bottom, int rows, int gap) {
        if (rows <= 0) return 0;
        return Math.max(0, height - header - top - bottom - rows * gap) / rows;
    }

    static int gapAfterColumn(int column, int columns, int gap) {
        return column >= 0 && column < columns - 1 ? Math.max(0, gap) : 0;
    }
}
