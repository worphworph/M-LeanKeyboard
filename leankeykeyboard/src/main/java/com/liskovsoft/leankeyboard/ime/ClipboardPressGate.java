package com.liskovsoft.leankeyboard.ime;

/** Separates the opening gesture from a new confirmation inside clipboard history. */
final class ClipboardPressGate {
    static final int NONE = 0, PASTE = 1, OPEN = 2;
    private long openingDown = -1, panelDown = -1;

    void keyDown(long time) { openingDown = time; panelDown = -1; }
    boolean isKeyDown(long time) { return openingDown >= 0 && openingDown == time; }
    void cancelKey() { openingDown = -1; }
    int keyUp(long down, long up, boolean canceled) {
        if (!isKeyDown(down)) return NONE;
        openingDown = -1;
        if (canceled) return NONE;
        return up - down >= 500 ? OPEN : PASTE;
    }
    void panelDown(long time) { panelDown = time; }
    boolean panelUp(long time, boolean canceled) {
        boolean matched = panelDown >= 0 && panelDown == time;
        panelDown = -1;
        return matched && !canceled;
    }
    void reset() { openingDown = -1; panelDown = -1; }
}
