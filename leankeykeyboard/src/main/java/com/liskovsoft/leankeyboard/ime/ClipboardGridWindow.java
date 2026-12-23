package com.liskovsoft.leankeyboard.ime;

/** Scroll by whole rows while preserving the original sequential selection. */
final class ClipboardGridWindow {
    private ClipboardGridWindow() {}
    static int firstVisible(int selected, int count, int columns, int visibleRows) {
        if (count <= 0 || columns <= 0 || visibleRows <= 0) return 0;
        int index = Math.max(0, Math.min(selected, count - 1));
        int rows = (count + columns - 1) / columns;
        return Math.min(Math.max(0, index / columns - visibleRows + 1),
                Math.max(0, rows - visibleRows)) * columns;
    }
}
