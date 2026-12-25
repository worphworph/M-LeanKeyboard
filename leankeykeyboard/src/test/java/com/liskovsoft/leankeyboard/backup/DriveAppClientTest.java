package com.liskovsoft.leankeyboard.backup;
import org.junit.Test;
import static org.junit.Assert.*;
public class DriveAppClientTest {
    @Test public void rejectsMissingOrMalformed(){
        assertNull(DriveAppClient.from("",""));
        assertNull(DriveAppClient.from("testclient.apps.googleusercontent.com",""));
        assertNull(DriveAppClient.from("testclient.example.com","test-secret"));
        assertNull(DriveAppClient.from("testclient.apps.googleusercontent.com","bad\nsecret"));
    }
    @Test public void acceptsCompleteDedicatedClient(){
        DriveAppClient a=DriveAppClient.from("testclient.apps.googleusercontent.com","fake-test-secret");
        assertNotNull(a);assertEquals("testclient.apps.googleusercontent.com",a.id);
    }
}
