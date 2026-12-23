package com.liskovsoft.leankeyboard.ime;

import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardPressGateTest {
    @Test public void shortPressStillPastes() {
        ClipboardPressGate gate = new ClipboardPressGate();
        gate.keyDown(100);
        assertEquals(ClipboardPressGate.PASTE, gate.keyUp(100, 599, false));
    }
    @Test public void openingReleaseCannotConfirmPaste() {
        ClipboardPressGate gate = new ClipboardPressGate();
        gate.keyDown(100);
        assertEquals(ClipboardPressGate.OPEN, gate.keyUp(100, 600, false));
        assertFalse(gate.panelUp(100, false));
        gate.panelDown(700);
        assertTrue(gate.panelUp(700, false));
        assertFalse(gate.panelUp(700, false));
    }
    @Test public void cancelledGestureDoesNotOpenOrPaste() {
        ClipboardPressGate gate = new ClipboardPressGate();
        gate.keyDown(100);
        assertEquals(ClipboardPressGate.NONE, gate.keyUp(100, 800, true));
        gate.keyDown(900);
        gate.reset();
        assertEquals(ClipboardPressGate.NONE, gate.keyUp(900, 1800, false));
    }
}
