package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class SystemClipboardFingerprintTest {
    @Test public void sameCurrentClipCannotResurrectButNewCopyCan(){
        String text="neutral synthetic clipboard";
        String a=SystemClipboardFingerprint.of(100,text);
        assertEquals(a,SystemClipboardFingerprint.of(100,text));
        assertNotEquals(a,SystemClipboardFingerprint.of(101,text));
        assertNotEquals(a,SystemClipboardFingerprint.of(100,"different"));
        assertEquals(64,a.length());assertFalse(a.contains(text));
        assertNull(SystemClipboardFingerprint.of(1,null));assertNull(SystemClipboardFingerprint.of(1,""));
        assertNull(SystemClipboardFingerprint.of(1,new String(new char[16385])));
        assertNotEquals(SystemClipboardFingerprint.of(1,new String(new char[]{(char)0xd800})),SystemClipboardFingerprint.of(1,"?"));
    }
}
