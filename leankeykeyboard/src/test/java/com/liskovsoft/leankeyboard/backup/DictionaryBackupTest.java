package com.liskovsoft.leankeyboard.backup;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.json.JSONArray;

public class DictionaryBackupTest {
    static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static char[] pass(){return "correct recovery phrase".toCharArray();}
    @Test public void recoveryOnAnotherDeviceAndTamperRejection()throws Exception{
        byte[] value=bytes("MLD1\n0|neutral|3|123\n"), a,b;
        try(DictionaryBackupCrypto.Key key=DictionaryBackupCrypto.create(pass())){
            a=DictionaryBackupCrypto.encrypt(key,value);b=DictionaryBackupCrypto.encrypt(key,value);
            assertFalse(Arrays.equals(a,b));assertFalse(new String(a,StandardCharsets.UTF_8).contains("neutral"));
        }
        try(DictionaryBackupCrypto.Key recovered=DictionaryBackupCrypto.recover(pass(),a)){
            assertArrayEquals(value,DictionaryBackupCrypto.decrypt(recovered,a));
            a[a.length-1]^=1;
            try{DictionaryBackupCrypto.decrypt(recovered,a);fail("tampering");}catch(java.security.GeneralSecurityException expected){}
        }
        try(DictionaryBackupCrypto.Key wrong=DictionaryBackupCrypto.recover("different recovery phrase".toCharArray(),b)){
            try{DictionaryBackupCrypto.decrypt(wrong,b);fail("wrong password");}catch(java.security.GeneralSecurityException expected){}
        }
        try{DictionaryBackupCrypto.recover(pass(),new byte[2000000]);fail("oversize");}catch(java.security.GeneralSecurityException expected){}
    }

    static final class Local implements DictionaryBackupCoordinator.Local {
        String remote; byte[] digest,key;long last;
        public DictionaryBackupCoordinator.State load(){
            return key==null?null:new DictionaryBackupCoordinator.State(remote,digest,last,DictionaryBackupCrypto.Key.fromWrappedPayload(key));
        }
        public void save(DictionaryBackupCoordinator.State s){remote=s.remoteId;digest=s.digest==null?null:s.digest.clone();key=s.key.wrappedPayload();last=s.lastSuccessMillis;}
    }
    static final class Remote implements DictionaryBackupCoordinator.Remote {
        String latest;Map<String,byte[]> copies=new HashMap<>();int calls,creates;
        boolean wrongRead;
        public String latest(){calls++;return latest;}
        public byte[] read(String id){calls++;byte[] b=copies.get(id).clone();if(wrongRead)b[b.length-1]^=1;return b;}
        public String create(byte[] encrypted){calls++;creates++;latest="backup"+creates;copies.put(latest,encrypted.clone());return latest;}
    }
    static final class Source implements DictionaryBackupSource {
        byte[] data=bytes("MLD1\n0|word|3|123\n"); boolean allow=true;
        public byte[] snapshot(){return data.clone();}
        public boolean restore(byte[] candidate,byte[] expected){
            if(!allow||!Arrays.equals(data,expected)||!new String(candidate,StandardCharsets.UTF_8).startsWith("MLD1\n"))return false;
            data=candidate.clone();return true;
        }
    }
    @Test public void onlyChangedAndNoBlindOverwriteAfterReinstall()throws Exception{
        Source s=new Source();Local l=new Local();Remote r=new Remote();
        DictionaryBackupCoordinator c=new DictionaryBackupCoordinator(s,l,r);
        assertEquals(DictionaryBackupCoordinator.Outcome.UNCHANGED,c.initialize(pass(),()->false));
        assertEquals(DictionaryBackupCoordinator.Outcome.BACKED_UP,c.sync(false,100,()->false));
        assertEquals(1,r.creates);assertEquals(100,l.last);
        int calls=r.calls;
        assertEquals(DictionaryBackupCoordinator.Outcome.UNCHANGED,c.sync(false,200,()->false));
        assertEquals(calls,r.calls);
        assertEquals(DictionaryBackupCoordinator.Outcome.UNCHANGED,c.sync(true,300,()->false));
        assertEquals(1,r.creates);assertEquals(100,l.last);
        s.data=bytes("MLD1\n0|word|4|456\n");
        assertEquals(DictionaryBackupCoordinator.Outcome.BACKED_UP,c.sync(false,400,()->false));
        assertEquals(2,r.creates);assertEquals(400,l.last);
        Source reinstall=new Source();Local newLocal=new Local();
        DictionaryBackupCoordinator fresh=new DictionaryBackupCoordinator(reinstall,newLocal,r);
        assertEquals(DictionaryBackupCoordinator.Outcome.RESTORE_REQUIRED,fresh.initialize(pass(),()->false));
        assertEquals(DictionaryBackupCoordinator.Outcome.NOT_CONFIGURED,fresh.sync(true,500,()->false));
        assertEquals(DictionaryBackupCoordinator.Outcome.RESTORE_REQUIRED,fresh.restore(pass(),false,600,()->false));
        assertEquals(DictionaryBackupCoordinator.Outcome.RESTORED,fresh.restore(pass(),true,700,()->false));
        assertArrayEquals(s.data,reinstall.data);assertEquals(700,newLocal.last);
        reinstall.data=bytes("MLD1\n0|new|1|789\n");
        assertEquals(DictionaryBackupCoordinator.Outcome.BACKED_UP,fresh.sync(false,800,()->false));
        assertEquals(DictionaryBackupCoordinator.Outcome.RESTORE_REQUIRED,c.sync(true,900,()->false));
        assertEquals(3,r.creates);
    }
    @Test public void badReadAndConcurrentLocalChangeDoNotAcknowledgeOrOverwrite()throws Exception{
        Source s=new Source();Local l=new Local();Remote r=new Remote();DictionaryBackupCoordinator c=new DictionaryBackupCoordinator(s,l,r);
        assertEquals(DictionaryBackupCoordinator.Outcome.UNCHANGED,c.initialize(pass(),()->false));
        r.wrongRead=true;
        assertEquals(DictionaryBackupCoordinator.Outcome.FAILED,c.sync(false,100,()->false));
        assertEquals(0,l.last);assertNull(l.remote);
        r.wrongRead=false;
        byte[] original=s.data.clone();s.allow=false;
        assertEquals(DictionaryBackupCoordinator.Outcome.RESTORE_REQUIRED,c.restore(pass(),true,200,()->false));
        assertArrayEquals(original,s.data);assertEquals(0,l.last);
        assertEquals(DictionaryBackupCoordinator.Outcome.CANCELLED,c.sync(true,300,()->true));
    }
    @Test public void deviceFlowUsesOnlyAppdataAndPollInterval()throws Exception{
        List<String> calls=new ArrayList<>();
        GoogleBackupHttp.Transport http=(method,url,headers,body,max)->{
            String form=new String(body,StandardCharsets.UTF_8);calls.add(url+" "+form);
            assertEquals("POST",method);assertTrue(url.startsWith("https://oauth2.googleapis.com/"));
            int n=calls.size();
            if(n==1)return new GoogleBackupHttp.Reply(200,bytes("{\"verification_url\":\"https://www.google.com/device\",\"user_code\":\"ABCD-1234\",\"device_code\":\"fixture-device-code\",\"expires_in\":600,\"interval\":5}"));
            if(n==2)return new GoogleBackupHttp.Reply(400,bytes("{\"error\":\"slow_down\"}"));
            if(n==3)return new GoogleBackupHttp.Reply(200,bytes(new JSONObject().put("refresh_token","fixture-refresh-token").put("scope",GoogleDeviceAuthorization.SCOPE).toString()));
            return new GoogleBackupHttp.Reply(200,bytes(new JSONObject().put("access_token","fixture-access-token").put("token_type","Bearer").put("scope",GoogleDeviceAuthorization.SCOPE).toString()));
        };
        GoogleDeviceAuthorization oauth=new GoogleDeviceAuthorization("fixture-client.apps.googleusercontent.com","fixture-secret",http);
        GoogleDeviceAuthorization.Session session=oauth.begin(1000);
        assertTrue(calls.get(0).contains("scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fdrive.appdata"));
        assertEquals(GoogleDeviceAuthorization.Status.WAIT,oauth.poll(session,5999).status);
        assertEquals(1,calls.size());
        assertEquals(GoogleDeviceAuthorization.Status.SLOW_DOWN,oauth.poll(session,6000).status);
        assertEquals(16000,session.nextPollMillis());
        assertEquals(GoogleDeviceAuthorization.Status.WAIT,oauth.poll(session,15000).status);
        GoogleDeviceAuthorization.Poll approved=oauth.poll(session,16000);
        assertEquals(GoogleDeviceAuthorization.Status.AUTHORIZED,approved.status);
        assertEquals("fixture-access-token",oauth.accessToken(approved.refreshToken));
    }
    @Test public void driveUsesAppDataImmutableEncryptedUploadOnly()throws Exception{
        byte[] opaque=new byte[54];Arrays.fill(opaque,(byte)23);
        List<String> calls=new ArrayList<>();
        GoogleBackupHttp.Transport http=(method,url,headers,body,max)->{
            calls.add(method+" "+url);
            assertEquals("Bearer fixture-access-token",headers.get("Authorization"));
            if(url.contains("spaces=appDataFolder")) return new GoogleBackupHttp.Reply(200,
                bytes(new JSONObject().put("files",new JSONArray()).toString()));
            if("POST".equals(method)){
                assertTrue(url.contains("uploadType=multipart"));
                String multipart=new String(body,StandardCharsets.UTF_8);
                assertTrue(multipart.contains("appDataFolder"));assertTrue(multipart.contains("mlean-dictionary-v1.enc"));
                assertFalse(multipart.contains("MLD1"));
                return new GoogleBackupHttp.Reply(200,bytes("{\"id\":\"fixture_id\"}"));
            }
            assertTrue(url.endsWith("/fixture_id?alt=media"));return new GoogleBackupHttp.Reply(200,opaque.clone());
        };
        GoogleDriveAppData drive=new GoogleDriveAppData("fixture-access-token",http);
        assertNull(drive.latest());assertEquals("fixture_id",drive.create(opaque));assertArrayEquals(opaque,drive.read("fixture_id"));
        assertTrue(calls.stream().noneMatch(x->x.startsWith("PUT")||x.startsWith("PATCH")||x.startsWith("DELETE")));
    }
}
