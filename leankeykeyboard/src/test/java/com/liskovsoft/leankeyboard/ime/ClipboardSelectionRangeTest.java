package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class ClipboardSelectionRangeTest {
    @Test public void secondOkExtractsOnlyFreshActualRange(){
        assertEquals("cde",ClipboardSelectionRange.freshText(7,7,102,105,"abcdef",100,2,5));
        assertEquals("CDE",ClipboardSelectionRange.freshText(7,7,105,102,"abCDEf",100,5,2));
        assertNull(ClipboardSelectionRange.freshText(7,7,102,105,"abcdef",100,1,5));
        assertNull(ClipboardSelectionRange.freshText(7,7,102,105,"abc",100,2,5));
    }
    @Test public void emptyCancelledStaleOrWrongRangeNeverCopies(){
        assertNull(ClipboardSelectionRange.freshText(7,7,102,102,"abcdef",100,2,2));
        assertNull(ClipboardSelectionRange.freshText(-1,7,102,105,"abcdef",100,2,5));
        assertNull(ClipboardSelectionRange.freshText(7,8,102,105,"abcdef",100,2,5));
        assertNull(ClipboardSelectionRange.freshText(7,7,102,105,null,100,2,5));
        assertNull(ClipboardSelectionRange.freshText(7,7,102,105,"abcdef",Integer.MAX_VALUE,2,5));
        assertNull(ClipboardSelectionRange.freshText(7,7,102,105,"abcdef",100,-1,5));
    }
}
