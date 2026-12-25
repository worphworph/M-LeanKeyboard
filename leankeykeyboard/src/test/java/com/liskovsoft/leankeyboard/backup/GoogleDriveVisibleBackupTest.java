package com.liskovsoft.leankeyboard.backup;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.io.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.Assert.*;

public class GoogleDriveVisibleBackupTest {
    static final String ROOT="https://www.googleapis.com/drive/v3/files";
    static final String FOLDER_TAG="mleanKeyboardBackupFolder",PAYLOAD_TAG="mleanKeyboardBackupPayload";
    static final String TAG="encrypted-dictionary-v1";
    static final byte[] OPAQUE=new byte[54];
    static JSONObject tagged(String key)throws org.json.JSONException{return new JSONObject().put(key,TAG);}
    static JSONObject folder(String id,String created)throws org.json.JSONException{
        return new JSONObject().put("id",id).put("name","M-Lean Keyboard")
                .put("mimeType","application/vnd.google-apps.folder").put("appProperties",tagged(FOLDER_TAG))
                .put("createdTime",created).put("trashed",false);
    }
    static JSONObject payload(String id,String parent,String created,int size)throws org.json.JSONException{
        return new JSONObject().put("id",id).put("name","mlean-dictionary-v1.enc")
                .put("mimeType","application/octet-stream").put("appProperties",tagged(PAYLOAD_TAG))
                .put("parents",new JSONArray().put(parent)).put("createdTime",created).put("size",size).put("trashed",false);
    }
    static GoogleBackupHttp.Reply reply(JSONObject o){return new GoogleBackupHttp.Reply(200,o.toString().getBytes(StandardCharsets.UTF_8));}
    static final class Mock implements GoogleBackupHttp.Transport {
        final List<JSONObject> folders=new ArrayList<>(),files=new ArrayList<>();
        final Map<String,byte[]> content=new HashMap<>();
        final List<String> calls=new ArrayList<>();
        int folderCreates,uploads;String lastParent;boolean incomplete,injectConcurrent;
        public GoogleBackupHttp.Reply call(String method,String url,Map<String,String> headers,byte[] body,int max)throws Exception{
            calls.add(method+" "+url);
            assertEquals("Bearer fixture-access-token",headers.get("Authorization"));
            assertFalse(method.equals("DELETE")||method.equals("PUT")||method.equals("PATCH"));
            if("GET".equals(method)&&url.startsWith(ROOT+"?")){
                String decoded=URLDecoder.decode(url,"UTF-8");
                assertTrue(decoded.contains("spaces=drive"));
                assertTrue(decoded.contains("appProperties has"));
                assertTrue(decoded.contains("trashed = false"));
                boolean folderQuery=decoded.contains(FOLDER_TAG);
                assertTrue(folderQuery||decoded.contains(PAYLOAD_TAG));
                List<JSONObject> rows=folderQuery?folders:files;
                JSONArray result=new JSONArray();
                for(int i=0;i<Math.min(folderQuery?20:2,rows.size());i++)result.put(rows.get(i));
                JSONObject json=new JSONObject().put("files",result).put("incompleteSearch",incomplete);
                if(rows.size()>(folderQuery?20:2))json.put("nextPageToken","fixture-next");
                return reply(json);
            }
            if("POST".equals(method)&&url.equals(ROOT+"?fields=id")){
                JSONObject meta=new JSONObject(new String(body,StandardCharsets.UTF_8));
                assertEquals("M-Lean Keyboard",meta.getString("name"));
                assertEquals("application/vnd.google-apps.folder",meta.getString("mimeType"));
                assertEquals(TAG,meta.getJSONObject("appProperties").getString(FOLDER_TAG));
                assertFalse(meta.has("parents"));
                String id="folder"+(++folderCreates);
                folders.add(folder(id,"2024-01-01T00:00:00Z"));
                if(injectConcurrent){files.add(payload("concurrent",id,"2024-02-01T00:00:00Z",54));content.put("concurrent",OPAQUE);}
                return reply(new JSONObject().put("id",id));
            }
            if("POST".equals(method)&&url.contains("uploadType=multipart")){
                String multipart=new String(body,StandardCharsets.ISO_8859_1);
                String boundary=headers.get("Content-Type").split("boundary=",2)[1];
                int start=multipart.indexOf("\r\n\r\n")+4,end=multipart.indexOf("\r\n--"+boundary,start);
                JSONObject meta=new JSONObject(multipart.substring(start,end));
                lastParent=meta.getJSONArray("parents").getString(0);
                assertTrue(folders.stream().anyMatch(f->lastParent.equals(f.optString("id"))));
                assertEquals(TAG,meta.getJSONObject("appProperties").getString(PAYLOAD_TAG));
                assertEquals("mlean-dictionary-v1.enc",meta.getString("name"));
                int mediaStart=multipart.indexOf("\r\n\r\n",end)+4;
                int mediaEnd=multipart.lastIndexOf("\r\n--"+boundary+"--");
                byte[] bytes=multipart.substring(mediaStart,mediaEnd).getBytes(StandardCharsets.ISO_8859_1);
                assertFalse(new String(bytes,StandardCharsets.UTF_8).startsWith("MLD1"));
                String id="backup"+(++uploads);
                content.put(id,bytes);
                files.add(0,payload(id,lastParent,String.format(Locale.ROOT,"2024-03-%02dT00:00:00Z",uploads),bytes.length));
                return reply(new JSONObject().put("id",id));
            }
            if("GET".equals(method)&&url.endsWith("?alt=media")){
                String id=url.substring(ROOT.length()+1,url.indexOf("?"));
                assertTrue(content.containsKey(id));return new GoogleBackupHttp.Reply(200,content.get(id).clone());
            }
            throw new AssertionError("unexpected provider operation");
        }
        GoogleDriveVisibleBackup drive(){return new GoogleDriveVisibleBackup("fixture-access-token",this);}
    }
    @Test public void firstBackupCreatesFolderOnlyOnUploadAndReinstallRestores()throws Exception{
        Mock m=new Mock();
        DictionaryBackupTest.Source source=new DictionaryBackupTest.Source();
        DictionaryBackupTest.Local local=new DictionaryBackupTest.Local();
        DictionaryBackupCoordinator c=new DictionaryBackupCoordinator(source,local,m.drive());
        assertEquals(DictionaryBackupCoordinator.Outcome.UNCHANGED,c.initialize(DictionaryBackupTest.pass(),()->false));
        assertEquals(0,m.folderCreates);assertEquals(0,m.uploads);
        assertEquals(DictionaryBackupCoordinator.Outcome.BACKED_UP,c.sync(true,100,()->false));
        assertEquals(1,m.folderCreates);assertEquals(1,m.uploads);
        assertEquals("folder1",m.lastParent);
        source.data=DictionaryBackupTest.bytes("MLD1\n0|example|4|456\n");
        assertEquals(DictionaryBackupCoordinator.Outcome.BACKED_UP,c.sync(true,200,()->false));
        assertEquals(1,m.folderCreates);assertEquals(2,m.uploads);
        DictionaryBackupTest.Source freshSource=new DictionaryBackupTest.Source();
        DictionaryBackupCoordinator fresh=new DictionaryBackupCoordinator(freshSource,new DictionaryBackupTest.Local(),m.drive());
        assertEquals(DictionaryBackupCoordinator.Outcome.RESTORE_REQUIRED,fresh.initialize(DictionaryBackupTest.pass(),()->false));
        assertEquals(DictionaryBackupCoordinator.Outcome.RESTORED,fresh.restore(DictionaryBackupTest.pass(),true,300,()->false));
        assertArrayEquals(source.data,freshSource.data);
    }
    @Test public void duplicatesCanonicalOldestThenLatestParentAndNoArbitraryRead()throws Exception{
        Mock m=new Mock();
        m.folders.add(folder("later","2024-02-01T00:00:00Z"));
        m.folders.add(folder("older","2024-01-01T00:00:00Z"));
        GoogleDriveVisibleBackup drive=m.drive();
        assertNull(drive.latest());
        try{drive.read("unrelated");fail("unverified ID");}catch(IllegalStateException expected){}
        assertEquals("backup1",drive.create(OPAQUE));
        assertEquals("older",m.lastParent);
        m.files.add(0,payload("latest_other","later","2024-04-01T00:00:00Z",54));
        m.content.put("latest_other",OPAQUE);
        assertEquals("latest_other",drive.latest());
        assertEquals("backup2",drive.create(OPAQUE));
        assertEquals("later",m.lastParent);
        assertEquals(0,m.folderCreates);
    }
    @Test public void movedOrTiedOrIncompleteMetadataAndConcurrentCreationFailClosed()throws Exception{
        Mock m=new Mock();m.folders.add(folder("folder1","2024-01-01T00:00:00Z"));
        m.files.add(payload("moved","unrelated","2024-04-01T00:00:00Z",54));
        try{m.drive().latest();fail("moved backup");}catch(IllegalStateException expected){}
        m.files.clear();m.files.add(payload("a","folder1","2024-04-01T00:00:00Z",54));
        m.files.add(payload("b","folder1","2024-04-01T00:00:00Z",54));
        try{m.drive().latest();fail("tied generations");}catch(IllegalStateException expected){}
        m.files.clear();m.incomplete=true;
        try{m.drive().latest();fail("incomplete listing");}catch(IllegalStateException expected){}
        Mock concurrent=new Mock();concurrent.injectConcurrent=true;
        GoogleDriveVisibleBackup drive=concurrent.drive();assertNull(drive.latest());
        try{drive.create(OPAQUE);fail("concurrent backup");}catch(IllegalStateException expected){}
        assertEquals(0,concurrent.uploads);
    }
    @Test public void oauthRecordPreservesLegacyAndNewScope()throws Exception{
        ByteArrayOutputStream raw=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(raw)){
            out.writeInt(1);out.writeUTF("fixture-client.apps.googleusercontent.com");
            out.writeUTF("fixture-secret");out.writeUTF("fixture-refresh");
        }
        BackupOAuthRecord legacy=BackupOAuthRecord.decode(raw.toByteArray());
        assertEquals(GoogleDeviceAuthorization.LEGACY_SCOPE,legacy.scope);
        assertEquals(legacy.scope,BackupOAuthRecord.decode(legacy.encode()).scope);
        BackupOAuthRecord fresh=new BackupOAuthRecord("fixture-client.apps.googleusercontent.com","fixture-secret","fixture-refresh",GoogleDeviceAuthorization.SCOPE);
        assertEquals(GoogleDeviceAuthorization.SCOPE,BackupOAuthRecord.decode(fresh.encode()).scope);
    }
    @Test public void authorizationErrorUsesOnlyWhitelistedReason()throws Exception{
        GoogleBackupHttp.Transport denied=(method,url,headers,body,max)->new GoogleBackupHttp.Reply(400,
                "{\"error\":\"invalid_scope\",\"error_description\":\"fixture-sensitive-description\"}".getBytes(StandardCharsets.UTF_8));
        GoogleDeviceAuthorization auth=new GoogleDeviceAuthorization("fixture-client.apps.googleusercontent.com","fixture-secret",denied);
        try{auth.begin(0);fail("scope refused");}
        catch(GoogleDeviceAuthorization.AuthorizationFailure e){
            assertEquals(GoogleDeviceAuthorization.Failure.INVALID_SCOPE,e.failure);
            assertEquals(400,e.httpStatus);assertEquals("INVALID_SCOPE",e.getMessage());
        }
        GoogleBackupHttp.Transport valid=(method,url,headers,body,max)->reply(new JSONObject()
                .put("verification_url","https://www.google.com/device/")
                .put("user_code","AbC D-2").put("device_code","fixture-device-code")
                .put("expires_in",600).put("interval",5));
        assertEquals("AbC D-2",new GoogleDeviceAuthorization("fixture-client.apps.googleusercontent.com","fixture-secret",valid).begin(0).userCode);
        GoogleBackupHttp.Transport wrong=(method,url,headers,body,max)->reply(new JSONObject()
                .put("verification_url","https://google.com.example.test/device")
                .put("user_code","ABCD").put("device_code","fixture-device-code")
                .put("expires_in",600).put("interval",5));
        try{new GoogleDeviceAuthorization("fixture-client.apps.googleusercontent.com","fixture-secret",wrong).begin(0);fail("untrusted URL");}
        catch(GoogleDeviceAuthorization.AuthorizationFailure e){assertEquals(GoogleDeviceAuthorization.Failure.INVALID_RESPONSE,e.failure);}
    }
}
