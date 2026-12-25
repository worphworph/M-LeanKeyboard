package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class ClipboardObserverPolicyTest {
    @Test public void independentImeAndReceiverOwnersShareLifetime(){
        assertFalse(ClipboardObserverPolicy.hasOwner(false,false));
        assertTrue(ClipboardObserverPolicy.hasOwner(true,false));
        assertTrue(ClipboardObserverPolicy.hasOwner(false,true));
        assertTrue(ClipboardObserverPolicy.hasOwner(true,true));
    }
    @Test public void defaultImeAndPrivacyAreRequired(){
        assertTrue(ClipboardObserverPolicy.mayImport(true,true,false,false));
        assertTrue(ClipboardObserverPolicy.mayImport(true,true,true,true));
        assertFalse(ClipboardObserverPolicy.mayImport(true,true,true,false));
        assertFalse(ClipboardObserverPolicy.mayImport(false,true,false,true));
        assertFalse(ClipboardObserverPolicy.mayImport(true,false,false,true));
    }
}
