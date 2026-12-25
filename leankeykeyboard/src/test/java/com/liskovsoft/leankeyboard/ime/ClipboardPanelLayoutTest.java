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
    @Test public void normalTvShowsTenTilesEvenAtTwoTimesDensity() {
        assertEquals(5, ClipboardPanelLayout.gridColumns(1920 - 32, 288));
        assertEquals(2, ClipboardPanelLayout.gridRows(400, 100, 128));
        assertEquals(5, ClipboardPanelLayout.gridColumns(1920 - 24, 216));
        assertEquals(2, ClipboardPanelLayout.gridRows(400, 75, 96));
    }
    @Test public void smallerLayoutsAdaptWithoutZeroDimensions() {
        assertEquals(3, ClipboardPanelLayout.gridColumns(450, 144));
        assertEquals(1, ClipboardPanelLayout.gridColumns(100, 144));
        assertEquals(1, ClipboardPanelLayout.gridRows(185, 50, 80));
        assertEquals(1, ClipboardPanelLayout.gridRows(40, 50, 80));
    }
}
