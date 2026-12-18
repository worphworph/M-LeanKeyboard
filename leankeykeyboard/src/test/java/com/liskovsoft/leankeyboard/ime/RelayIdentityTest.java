package com.liskovsoft.leankeyboard.ime;
import org.junit.Test;
import static org.junit.Assert.*;
public class RelayIdentityTest {
    @Test public void hashAndRandomCredentials() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",RelayIdentity.hash("abc"));
        String a=RelayIdentity.random(32), b=RelayIdentity.random(32);
        assertTrue(a.matches("[a-f0-9]{64}"));
        assertTrue(b.matches("[a-f0-9]{64}"));
        assertNotEquals(a,b);
    }
}
