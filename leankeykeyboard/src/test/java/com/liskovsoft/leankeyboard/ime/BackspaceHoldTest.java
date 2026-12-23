package com.liskovsoft.leankeyboard.ime;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class BackspaceHoldTest {
    @Test public void shortPressDeletesOneCharacter() {
        BackspaceHold hold = new BackspaceHold();
        hold.start();
        assertEquals(0, hold.advance(499, false));
        assertEquals(BackspaceHold.CHARACTER, hold.advance(499, true));
        assertEquals(0, hold.advance(2500, true));
    }
    @Test public void longHoldDeletesOneWordThenOneLine() {
        BackspaceHold hold = new BackspaceHold();
        hold.start();
        assertEquals(BackspaceHold.WORD, hold.advance(500, false));
        assertEquals(0, hold.advance(1999, false));
        assertEquals(BackspaceHold.LINE, hold.advance(2000, false));
        assertEquals(0, hold.advance(5000, true));
    }
    @Test public void sparseRepeatsAndCancellation() {
        BackspaceHold hold = new BackspaceHold();
        hold.start();
        assertEquals(BackspaceHold.WORD | BackspaceHold.LINE, hold.advance(2100, true));
        hold.start();
        hold.cancel();
        assertEquals(0, hold.advance(3000, false));
    }
}
