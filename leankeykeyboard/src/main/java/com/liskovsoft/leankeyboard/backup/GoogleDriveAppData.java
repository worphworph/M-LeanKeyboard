package com.liskovsoft.leankeyboard.backup;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.security.SecureRandom;

/** Drive appDataFolder only. Immutable generations: no update/delete or general Drive listing. */
public final class GoogleDriveAppData implements DictionaryBackupCoordinator.Remote {
    private static final String ROOT="https://www.googleapis.com/drive/v3/files";
    private static final String NAME="mlean-dictionary-v1.enc";
    private final GoogleBackupHttp.Transport http;
    private final String access;
    public GoogleDriveAppData(String access){this(access,GoogleBackupHttp.LIVE);}
    GoogleDriveAppData(String access,GoogleBackupHttp.Transport http){
        if(access==null||!access.matches("[A-Za-z0-9._~+/-]{8,4096}={0,2}"))throw new IllegalArgumentException("invalid_access_token");
        this.access=access;this.http=http;
    }
    private Map<String,String> headers(String type){
        Map<String,String> h=new HashMap<>();h.put("Authorization","Bearer "+access);
        if(type!=null)h.put("Content-Type",type);return h;
    }
    private static String id(String value){
        if(value==null||!value.matches("[A-Za-z0-9_-]{1,200}"))throw new IllegalArgumentException("invalid_backup_id");
        return value;
    }
    private static JSONObject json(GoogleBackupHttp.Reply r)throws Exception{
        if(r.code<200||r.code>=300)throw new IllegalStateException("drive_request_failed");
        return new JSONObject(new String(r.bytes,StandardCharsets.UTF_8));
    }
    @Override public String latest()throws Exception{
        String query=URLEncoder.encode("name = '"+NAME+"' and trashed = false","UTF-8");
        JSONObject j=json(http.call("GET",ROOT+"?spaces=appDataFolder&q="+query+
            "&orderBy=createdTime%20desc&pageSize=2&fields=nextPageToken,files(id,name,createdTime,size,mimeType)",
            headers(null),null,32768));
        JSONArray list=j.optJSONArray("files");
        if(list==null||list.length()>2)throw new IllegalStateException("invalid_backup_list");
        if(list.length()==0){
            if(j.has("nextPageToken"))throw new IllegalStateException("ambiguous_backup_list");
            return null;
        }
        JSONObject first=list.getJSONObject(0);
        if(!NAME.equals(first.optString("name"))||!"application/octet-stream".equals(first.optString("mimeType"))||
            first.optLong("size")<=0||first.optLong("size")>DictionaryBackupCrypto.MAX_ENVELOPE||
            first.optString("createdTime").isEmpty())throw new IllegalStateException("invalid_backup_metadata");
        if(list.length()>1&&first.optString("createdTime").equals(list.getJSONObject(1).optString("createdTime")))
            throw new IllegalStateException("ambiguous_backup_generation");
        return id(first.optString("id"));
    }
    @Override public byte[] read(String file)throws Exception{
        GoogleBackupHttp.Reply r=http.call("GET",ROOT+"/"+id(file)+"?alt=media",headers(null),null,DictionaryBackupCrypto.MAX_ENVELOPE);
        if(r.code!=200||r.bytes.length<54||r.bytes.length>DictionaryBackupCrypto.MAX_ENVELOPE)
            throw new IllegalStateException("invalid_backup_download");
        return r.bytes;
    }
    @Override public String create(byte[] encrypted)throws Exception{
        if(encrypted==null||encrypted.length<54||encrypted.length>DictionaryBackupCrypto.MAX_ENVELOPE)
            throw new IllegalArgumentException("invalid_backup_payload");
        String boundary="mlean_"+UUID.randomUUID().toString().replace("-","");
        JSONObject metadata=new JSONObject().put("name",NAME).put("mimeType","application/octet-stream")
            .put("parents",new JSONArray().put("appDataFolder"));
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        body.write(("--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+
            metadata+"\r\n--"+boundary+"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(encrypted);body.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        JSONObject result=json(http.call("POST","https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id",
            headers("multipart/related; boundary="+boundary),body.toByteArray(),32768));
        return id(result.optString("id"));
    }
}
