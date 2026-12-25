package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class TvBridgeClipboardTagTest {
    @Test public void onlyExplicitTaggedPlainTextInAllowedEditor(){
        String id="12345678-1234-1234-1234-123456789abc";
        assertEquals(id,TvBridgeClipboardTag.eligibleId(true,TvBridgeClipboardTag.LABEL,true,true,false,id,null));
        assertNull(TvBridgeClipboardTag.eligibleId(false,TvBridgeClipboardTag.LABEL,true,true,false,id,null));
        assertNull(TvBridgeClipboardTag.eligibleId(true,"Other",true,true,false,id,null));
        assertNull(TvBridgeClipboardTag.eligibleId(true,TvBridgeClipboardTag.LABEL,false,true,false,id,null));
        assertNull(TvBridgeClipboardTag.eligibleId(true,TvBridgeClipboardTag.LABEL,true,false,false,id,null));
        assertNull(TvBridgeClipboardTag.eligibleId(true,TvBridgeClipboardTag.LABEL,true,true,true,id,null));
        assertNull(TvBridgeClipboardTag.eligibleId(true,TvBridgeClipboardTag.LABEL,true,true,false,id,id));
        assertNull(TvBridgeClipboardTag.eligibleId(true,TvBridgeClipboardTag.LABEL,true,true,false,"invalid",null));
    }
}
