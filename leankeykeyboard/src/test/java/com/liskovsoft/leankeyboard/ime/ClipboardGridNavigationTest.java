package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardGridNavigationTest {
    @Test public void arrowsMoveDirectlyAndOkMeansPaste() {
        ClipboardGridNavigation n = new ClipboardGridNavigation(5, 2);
        n.horizontal(1, 24); assertEquals(1, n.selected());
        n.vertical(1, 24); assertEquals(6, n.selected());
        n.horizontal(1, 24); assertEquals(7, n.selected());
        n.vertical(-1, 24); assertEquals(2, n.selected());
        assertFalse(n.inActions()); assertEquals(0, n.action());
    }
    @Test public void bottomRowReachesActionsAndDownPagesOlderHistory() {
        ClipboardGridNavigation n = new ClipboardGridNavigation(5, 2);
        n.select(8, 24); n.vertical(1, 24);
        assertTrue(n.inActions()); assertEquals(0, n.action());
        for (int i=1; i<8; i++) { n.horizontal(1,24); assertEquals(i,n.action()); }
        n.horizontal(1,24); assertEquals(0,n.action());
        n.vertical(-1,24); assertFalse(n.inActions()); assertEquals(8,n.selected());
        n.vertical(1,24); n.vertical(1,24);
        assertFalse(n.inActions()); assertEquals(13,n.selected()); assertEquals(10,n.pageStart());
        n.vertical(-1,24); assertEquals(8,n.selected());
    }
    @Test public void rightWrapsAcrossPagesAndClampsAtLast() {
        ClipboardGridNavigation n = new ClipboardGridNavigation(5, 2);
        n.select(9,11); n.horizontal(1,11); assertEquals(10,n.selected());
        assertEquals(10,n.pageStart()); n.horizontal(1,11); assertEquals(10,n.selected());
        n.vertical(1,11); assertTrue(n.inActions()); n.vertical(1,11);
        assertTrue(n.inActions()); n.vertical(-1,11); assertFalse(n.inActions());
        n.sync(2); assertEquals(1,n.selected()); assertEquals(0,n.pageStart());
    }
    @Test public void shortFinalRowAndEmptyHistoryStaySafe() {
        ClipboardGridNavigation n = new ClipboardGridNavigation(5,2);
        n.select(4,7); n.vertical(1,7); assertEquals(6,n.selected());
        n.vertical(1,7); assertTrue(n.inActions());
        n.sync(0); assertEquals(0,n.selected()); assertTrue(n.inActions()); assertEquals(7,n.action());
        n.horizontal(-1,0); assertEquals(7,n.action()); n.vertical(-1,0); assertTrue(n.inActions());
    }
}
