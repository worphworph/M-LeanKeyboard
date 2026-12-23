package com.liskovsoft.leankeyboard.ime;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ClipboardGridWindowTest {
    @Test public void firstSixEntriesShareWindow() {
        assertEquals(0, ClipboardGridWindow.firstVisible(0, 30, 3, 2));
        assertEquals(0, ClipboardGridWindow.firstVisible(5, 30, 3, 2));
    }
    @Test public void scrollFollowsSelectionInWholeRows() {
        assertEquals(3, ClipboardGridWindow.firstVisible(6, 30, 3, 2));
        assertEquals(24, ClipboardGridWindow.firstVisible(29, 30, 3, 2));
        assertEquals(3, ClipboardGridWindow.firstVisible(6, 7, 3, 2));
        assertEquals(0, ClipboardGridWindow.firstVisible(0, 0, 3, 2));
    }
}
