package com.liskovsoft.leankeyboard.ime;

/** Geometry only: preserve the measured keyboard height and never inflate the IME. */
final class ClipboardPanelLayout {
    private ClipboardPanelLayout() {}

    static int panelHeight(int measuredRootHeight, int paddingTop, int paddingBottom) {
        return Math.max(0, measuredRootHeight - Math.max(0, paddingTop) - Math.max(0, paddingBottom));
    }

    static int visibleRows(int height, int fixedChrome, int minimumRowHeight) {
        if (minimumRowHeight <= 0) return 1;
        return Math.max(1, Math.min(5, Math.max(0, height - fixedChrome) / minimumRowHeight));
    }
}
