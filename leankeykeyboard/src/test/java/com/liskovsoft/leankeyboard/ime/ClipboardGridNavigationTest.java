package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardGridNavigationTest {
    private static int visibleTileFocus(ClipboardGridNavigation n,int count){
        int focused=0;
        for(int i=n.pageStart();i<Math.min(count,n.pageStart()+n.pageSize());i++)
            if(n.tileFocused(i))focused++;
        return focused;
    }
    @Test public void arrowsMoveDirectlyAndOkMeansPaste() {
        ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
        assertEquals(1,visibleTileFocus(n,24));assertEquals(0,n.action());
        n.horizontal(1,24);assertEquals(1,n.selected());
        n.vertical(1,24);assertEquals(6,n.selected());
        n.horizontal(1,24);assertEquals(7,n.selected());
        n.vertical(-1,24);assertEquals(2,n.selected());
        assertFalse(n.inActions());assertEquals(0,n.action());
    }
    @Test public void topHeaderOneFocusAndDownReturnsRememberedTile(){
        ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
        n.select(8,24);n.vertical(-1,24);assertEquals(3,n.selected());
        n.vertical(-1,24);assertTrue(n.inActions());assertEquals(0,visibleTileFocus(n,24));
        for(int i=1;i<8;i++){n.horizontal(1,24);assertEquals(i,n.action());assertEquals(0,visibleTileFocus(n,24));}
        n.horizontal(1,24);assertEquals(0,n.action());
        n.vertical(1,24);assertFalse(n.inActions());assertEquals(3,n.selected());
        assertTrue(n.tileFocused(3));assertEquals(1,visibleTileFocus(n,24));
    }
    @Test public void downPagesOlderAndHeaderUpPagesNewer(){
        ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
        n.select(8,24);n.vertical(1,24);assertEquals(13,n.selected());assertEquals(10,n.pageStart());
        n.vertical(-1,24);assertTrue(n.inActions());assertEquals(0,visibleTileFocus(n,24));
        n.vertical(-1,24);assertFalse(n.inActions());assertEquals(8,n.selected());assertEquals(0,n.pageStart());
        n.vertical(1,24);n.vertical(1,24);assertEquals(18,n.selected());
        n.vertical(1,24);assertEquals(23,n.selected());assertEquals(20,n.pageStart());
        n.vertical(1,24);assertEquals(23,n.selected());
    }
    @Test public void shortFinalRowAndEmptyHistoryStaySafe(){
        ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
        n.select(4,7);n.vertical(1,7);assertEquals(6,n.selected());
        n.vertical(1,7);assertEquals(6,n.selected());assertFalse(n.inActions());
        n.vertical(-1,7);n.vertical(-1,7);assertTrue(n.inActions());assertEquals(0,visibleTileFocus(n,7));
        n.sync(0);assertEquals(0,n.selected());assertTrue(n.inActions());assertEquals(7,n.action());
        n.horizontal(-1,0);assertEquals(7,n.action());n.vertical(1,0);assertTrue(n.inActions());
    }
    @Test public void rightCrossPageAndActionFocusDirectlyPreservesIndex(){
        ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
        n.select(9,11);n.horizontal(1,11);assertEquals(10,n.selected());assertEquals(10,n.pageStart());
        n.horizontal(1,11);assertEquals(10,n.selected());
        n.focusAction(5);assertEquals(0,visibleTileFocus(n,11));assertEquals(10,n.selected());
        n.vertical(1,11);assertEquals(10,n.selected());assertTrue(n.tileFocused(10));assertEquals(1,visibleTileFocus(n,11));
        assertEquals(5,n.action());assertTrue(n.armed());
        n.sync(2);assertEquals(1,n.selected());assertEquals(0,n.pageStart());
    }
    @Test public void allTargetedOperationsSurviveDownAndGridMovement(){
        for(int action:new int[]{1,2,5,6}){
            ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
            n.focusAction(action);
            n.vertical(1,24);
            assertTrue(n.armed());assertEquals(action,n.action());
            n.horizontal(1,24);n.vertical(1,24);n.horizontal(1,24);
            assertEquals(7,n.selected());assertEquals(action,n.action());assertEquals(1,visibleTileFocus(n,24));
            assertTrue(n.cancelMode(24));assertFalse(n.armed());assertEquals(0,n.action());
        }
    }
    @Test public void toolbarOkArmsTargetButGlobalActionsAreNotArmed(){
        for(int action:new int[]{1,2,5,6}){
            ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
            n.focusAction(action);n.enterTargetSelection(12);
            assertEquals(action,n.action());assertFalse(n.inActions());
            n.select(8,12);assertEquals(action,n.action());
        }
        for(int action:new int[]{3,4,7}){
            ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
            n.focusAction(action);n.enterTargetSelection(12);
            assertTrue(n.inActions());assertFalse(n.armed());assertEquals(action,n.action());
            n.vertical(1,12);assertFalse(n.inActions());assertEquals(0,n.action());
        }
    }
    @Test public void stableTargetRemapsAndMissingTargetRejectsReplacement(){
        ClipboardGridNavigation n=new ClipboardGridNavigation(5,2);
        String[] original={"newest","middle","older","chosen"};
        n.select(3,4);n.rememberSelection(4,i->original[i]);
        n.focusAction(2);n.enterTargetSelection(4);
        String[] reordered={"arrival","chosen","middle","older","newest"};
        assertTrue(n.syncEntries(5,i->reordered[i]));
        assertEquals(1,n.selected());assertEquals(2,n.action());
        String[] removed={"arrival","middle","older","newest"};
        assertFalse(n.syncEntries(4,i->removed[i]));
        assertTrue(n.syncEntries(4,i->removed[i])); // replacement only after new deliberate input
    }
}
