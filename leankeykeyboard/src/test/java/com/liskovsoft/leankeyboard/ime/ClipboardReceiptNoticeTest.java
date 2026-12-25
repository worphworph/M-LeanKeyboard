package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClipboardReceiptNoticeTest {
    @Test public void onlyVerifiedCopyClaimsOnce(){
        ClipboardReceiptNotice gate=new ClipboardReceiptNotice();
        String id="neutral_message_1234";
        assertFalse(gate.claim(id,false));
        assertTrue(gate.claim(id,true));
        assertFalse(gate.claim(id,true));
        assertTrue(gate.claim("neutral_message_5678",true));
    }
    @Test public void rejectsInvalidIdsAndBoundsRecentReceipts(){
        ClipboardReceiptNotice gate=new ClipboardReceiptNotice();
        assertFalse(gate.claim(null,true));assertFalse(gate.claim("",true));
        assertFalse(gate.claim("contains space here",true));
        for(int i=0;i<512;i++)assertTrue(gate.claim(String.format(java.util.Locale.ROOT,"neutral_test_%04d",i),true));
        assertFalse(gate.claim("neutral_test_0000",true));
        assertTrue(gate.claim("neutral_test_0512",true));
        assertFalse(gate.claim("neutral_test_0001",true));
        assertFalse(gate.claim("neutral_test_0512",true));
    }
}
