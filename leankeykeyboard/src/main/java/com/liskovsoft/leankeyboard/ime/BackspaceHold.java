package com.liskovsoft.leankeyboard.ime;

/** One word and one line at most per uninterrupted Backspace gesture. */
final class BackspaceHold {
    static final int CHARACTER = 1, WORD = 2, LINE = 4;
    private boolean active;
    private int emitted;

    void start() { active = true; emitted = 0; }
    void cancel() { active = false; emitted = 0; }

    int advance(long elapsedMs, boolean release) {
        if (!active) return 0;
        int desired = elapsedMs >= 2000 ? WORD | LINE
                : elapsedMs >= 500 ? WORD : release ? CHARACTER : 0;
        int next = desired & ~emitted;
        emitted |= next;
        if (release) active = false;
        return next;
    }
}
