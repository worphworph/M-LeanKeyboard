package com.liskovsoft.leankeyboard.backup;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

/** drive.file only: application-tagged visible folder and immutable encrypted backup generations. */
public final class GoogleDriveVisibleBackup implements DictionaryBackupCoordinator.Remote {
    private static final String ROOT="https://www.googleapis.com/drive/v3/files";
    private static final String FOLDER_NAME="M-Lean Keyboard";
    private static final String PAYLOAD_NAME="mlean-dictionary-v1.enc";
    private static final String FOLDER_MIME="application/vnd.google-apps.folder";
    private static final String PAYLOAD_MIME="application/octet-stream";
    private static final String FOLDER_TAG="mleanKeyboardBackupFolder";
    private static final String PAYLOAD_TAG="mleanKeyboardBackupPayload";
    private static final String TAG_VALUE="encrypted-dictionary-v1";
    private static final int MAX_FOLDERS=20;
    private final String access;
    private final GoogleBackupHttp.Transport http;
    private final Set<String> readable=new HashSet<>();
    private List<Folder> folders=Collections.emptyList();
    private Backup latest;
    private boolean observed;

    public GoogleDriveVisibleBackup(String access){this(access,GoogleBackupHttp.LIVE);}
    GoogleDriveVisibleBackup(String access,GoogleBackupHttp.Transport http){
        if(access==null||!access.matches("[A-Za-z0-9._~+/-]{8,4096}={0,2}"))
            throw new IllegalArgumentException("invalid_access_token");
        this.access=access;this.http=http;
    }
    private static final class Folder {
        final String id; final Instant created;
        Folder(String id,Instant created){this.id=id;this.created=created;}
    }
    private static final class Backup {
        final String id,parent;final Instant created;
        Backup(String id,String parent,Instant created){this.id=id;this.parent=parent;this.created=created;}
    }
    private Map<String,String> headers(String type){
        Map<String,String> h=new HashMap<>();h.put("Authorization","Bearer "+access);
        if(type!=null)h.put("Content-Type",type);return h;
    }
    private static String id(String value){
        if(value==null||!value.matches("[A-Za-z0-9_-]{1,200}"))
            throw new IllegalArgumentException("invalid_backup_id");
        return value;
    }
    private static JSONObject json(GoogleBackupHttp.Reply r)throws Exception{
        if(r.code<200||r.code>=300)throw new IllegalStateException("drive_request_failed");
        return new JSONObject(new String(r.bytes,StandardCharsets.UTF_8));
    }
    private String listUrl(String query,int pageSize,String order,String fields)throws Exception{
        return ROOT+"?spaces=drive&q="+URLEncoder.encode(query,"UTF-8")+
                "&pageSize="+pageSize+"&orderBy="+URLEncoder.encode(order,"UTF-8")+"&fields="+URLEncoder.encode(fields,"UTF-8");
    }
    private static String taggedQuery(String key,String mime){
        // Constants only. No user-supplied strings and no untagged-file query.
        return "trashed = false and mimeType = '"+mime+"' and appProperties has { key='"+key+"' and value='"+TAG_VALUE+"' }";
    }
    private static void requireTag(JSONObject item,String key,String mime){
        JSONObject properties=item.optJSONObject("appProperties");
        if(properties==null||!TAG_VALUE.equals(properties.optString(key))||
                !mime.equals(item.optString("mimeType"))||item.optBoolean("trashed",false))
            throw new IllegalStateException("invalid_tagged_metadata");
    }
    private List<Folder> findFolders()throws Exception{
        JSONObject result=json(http.call("GET",listUrl(taggedQuery(FOLDER_TAG,FOLDER_MIME),MAX_FOLDERS,
                "createdTime asc","nextPageToken,incompleteSearch,files(id,name,mimeType,createdTime,appProperties,trashed)"),
                headers(null),null,32768));
        JSONArray rows=result.optJSONArray("files");
        // Bound duplicate folders, never scan or clean unrelated visible Drive files.
        if(result.optBoolean("incompleteSearch",false)||rows==null||rows.length()>MAX_FOLDERS||!result.optString("nextPageToken").isEmpty())
            throw new IllegalStateException("ambiguous_backup_folders");
        List<Folder> found=new ArrayList<>();
        Set<String> unique=new HashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject item=rows.getJSONObject(i);
            requireTag(item,FOLDER_TAG,FOLDER_MIME);
            String folderId=id(item.optString("id"));
            if(!unique.add(folderId))throw new IllegalStateException("duplicate_folder_id");
            found.add(new Folder(folderId,Instant.parse(item.optString("createdTime"))));
        }
        // Stable canonical selection even if an earlier interrupted request made duplicate folders.
        found.sort(Comparator.comparing((Folder f)->f.created).thenComparing(f->f.id));
        return found;
    }
    private Backup parseBackup(JSONObject item,Set<String> folderIds)throws Exception{
        requireTag(item,PAYLOAD_TAG,PAYLOAD_MIME);
        long size=item.optLong("size",-1);
        JSONArray parents=item.optJSONArray("parents");
        if(size<54||size>DictionaryBackupCrypto.MAX_ENVELOPE||parents==null||parents.length()!=1)
            throw new IllegalStateException("invalid_backup_metadata");
        String parent=id(parents.getString(0));
        if(!folderIds.contains(parent))throw new IllegalStateException("backup_outside_tagged_folder");
        return new Backup(id(item.optString("id")),parent,Instant.parse(item.optString("createdTime")));
    }
    @Override public String latest()throws Exception{
        List<Folder> found=findFolders();
        Set<String> folderIds=new HashSet<>();
        for(Folder folder:found)folderIds.add(folder.id);
        // Query only our payload tag across the app's drive.file-visible files. This deliberately
        // detects a moved tagged payload rather than silently treating it as no backup.
        JSONObject result=json(http.call("GET",listUrl(taggedQuery(PAYLOAD_TAG,PAYLOAD_MIME),2,
                "createdTime desc","nextPageToken,incompleteSearch,files(id,name,mimeType,createdTime,size,parents,appProperties,trashed)"),
                headers(null),null,32768));
        JSONArray rows=result.optJSONArray("files");
        if(result.optBoolean("incompleteSearch",false)||rows==null||rows.length()>2||(rows.length()<2&&!result.optString("nextPageToken").isEmpty()))
            throw new IllegalStateException("ambiguous_backup_list");
        Backup first=rows.length()==0?null:parseBackup(rows.getJSONObject(0),folderIds);
        if(rows.length()==2){
            Backup second=parseBackup(rows.getJSONObject(1),folderIds);
            if(first.id.equals(second.id)||!first.created.isAfter(second.created))
                throw new IllegalStateException("ambiguous_backup_generation");
        }
        folders=found;latest=first;observed=true;
        if(first!=null)readable.add(first.id);
        return first==null?null:first.id;
    }
    private void createFolder()throws Exception{
        JSONObject metadata=new JSONObject().put("name",FOLDER_NAME).put("mimeType",FOLDER_MIME)
                .put("appProperties",new JSONObject().put(FOLDER_TAG,TAG_VALUE));
        // Omitting parents creates a normal visible folder in My Drive root.
        JSONObject response=json(http.call("POST",ROOT+"?fields=id",headers("application/json; charset=UTF-8"),
                metadata.toString().getBytes(StandardCharsets.UTF_8),32768));
        id(response.optString("id")); // Re-list rather than trusting or blindly using an unobserved parent.
    }
    @Override public byte[] read(String file)throws Exception{
        String checked=id(file);
        if(!readable.contains(checked))throw new IllegalStateException("unverified_backup_id");
        GoogleBackupHttp.Reply r=http.call("GET",ROOT+"/"+checked+"?alt=media",headers(null),null,DictionaryBackupCrypto.MAX_ENVELOPE);
        if(r.code!=200||r.bytes.length<54||r.bytes.length>DictionaryBackupCrypto.MAX_ENVELOPE)
            throw new IllegalStateException("invalid_backup_download");
        return r.bytes;
    }
    @Override public String create(byte[] encrypted)throws Exception{
        if(encrypted==null||encrypted.length<54||encrypted.length>DictionaryBackupCrypto.MAX_ENVELOPE)
            throw new IllegalArgumentException("invalid_backup_payload");
        if(!observed)throw new IllegalStateException("backup_not_checked");
        String expected=latest==null?null:latest.id;
        if(!Objects.equals(expected,latest()))throw new IllegalStateException("backup_changed");
        if(folders.isEmpty()){
            createFolder();
            // A concurrent backup appearing while creating a folder must not be superseded.
            if(!Objects.equals(expected,latest())||folders.isEmpty())throw new IllegalStateException("backup_folder_unavailable");
        }
        // If existing backups span duplicate folders, append to the newest generation's folder;
        // otherwise pick oldest tagged folder by creation time, then ID. No cleanup or deletion.
        String parent=latest==null?folders.get(0).id:latest.parent;
        JSONObject metadata=new JSONObject().put("name",PAYLOAD_NAME).put("mimeType",PAYLOAD_MIME)
                .put("parents",new JSONArray().put(parent))
                .put("appProperties",new JSONObject().put(PAYLOAD_TAG,TAG_VALUE));
        String boundary="mlean_"+UUID.randomUUID().toString().replace("-","");
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        body.write(("--"+boundary+"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"+
                metadata+"\r\n--"+boundary+"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(encrypted);body.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
        JSONObject result=json(http.call("POST","https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id",
                headers("multipart/related; boundary="+boundary),body.toByteArray(),32768));
        String created=id(result.optString("id"));
        if(readable.contains(created)||Objects.equals(created,expected))throw new IllegalStateException("unexpected_backup_id");
        readable.add(created);
        return created;
    }
}
