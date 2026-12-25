package com.liskovsoft.leankeyboard.ime;

import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardPanelLayoutTest {
    @Test public void shieldKeepsNormalKeyboardHeight() {
        assertEquals(400, ClipboardPanelLayout.panelHeight(412, 0, 12));
        assertEquals(412, ClipboardPanelLayout.panelHeight(412, 0, 0));
        assertEquals(0, ClipboardPanelLayout.panelHeight(0, 0, 0));
        assertEquals(0, ClipboardPanelLayout.panelHeight(5, 3, 4));
    }

    @Test public void normalTvShowsFiveReadableRows() {
        assertEquals(5, ClipboardPanelLayout.visibleRows(400, 50, 38));
        assertEquals(5, ClipboardPanelLayout.visibleRows(400, 75, 57));
        assertEquals(5, ClipboardPanelLayout.visibleRows(1000, 50, 38));
    }

    @Test public void smallerLayoutsKeepRowsReadable() {
        assertEquals(3, ClipboardPanelLayout.visibleRows(185, 50, 38));
        assertEquals(1, ClipboardPanelLayout.visibleRows(80, 50, 38));
        assertEquals(1, ClipboardPanelLayout.visibleRows(0, 50, 38));
    }
}
