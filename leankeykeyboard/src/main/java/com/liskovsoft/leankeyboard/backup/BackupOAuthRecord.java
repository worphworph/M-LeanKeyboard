package com.liskovsoft.leankeyboard.backup;

import java.io.*;

/** Private wrapped record payload. Legacy v1 records keep their original appData scope. */
final class BackupOAuthRecord {
    final String clientId,clientSecret,refresh,scope;
    BackupOAuthRecord(String clientId,String secret,String refresh,String scope){
        new GoogleDeviceAuthorization(clientId,secret,scope);
        if(refresh==null||refresh.length()<8||refresh.length()>4096)throw new IllegalArgumentException("invalid_refresh");
        this.clientId=clientId;this.clientSecret=secret;this.refresh=refresh;this.scope=scope;
    }
    static BackupOAuthRecord decode(byte[] bytes)throws IOException{
        if(bytes==null||bytes.length>8192)throw new IOException("invalid_oauth_record");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            int version=in.readInt();
            if(version!=1&&version!=2)throw new IOException("invalid_oauth_record");
            String id=in.readUTF(),secret=in.readUTF(),refresh=in.readUTF();
            String scope=version==1?GoogleDeviceAuthorization.LEGACY_SCOPE:in.readUTF();
            if(in.read()!=-1)throw new IOException("invalid_oauth_record");
            return new BackupOAuthRecord(id,secret,refresh,scope);
        }catch(IllegalArgumentException e){throw new IOException("invalid_oauth_record");}
    }
    byte[] encode()throws IOException{
        ByteArrayOutputStream raw=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(raw)){
            out.writeInt(2);out.writeUTF(clientId);out.writeUTF(clientSecret);out.writeUTF(refresh);out.writeUTF(scope);
            out.flush();return raw.toByteArray();
        }
    }
}
