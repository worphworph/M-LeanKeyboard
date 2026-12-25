package com.liskovsoft.leankeyboard.backup;

import android.content.Context;
import java.io.*;
import java.util.Arrays;

/** OAuth client identity and refresh token are wrapped at rest. User tokens are never built into APK. */
final class AndroidDictionaryBackupOAuth {
    private final AndroidBackupSecrets vault;
    AndroidDictionaryBackupOAuth(Context context){vault=new AndroidBackupSecrets(context);}
    static final class Config {
        final String clientId,clientSecret,refresh;
        Config(String clientId,String clientSecret,String refresh){this.clientId=clientId;this.clientSecret=clientSecret;this.refresh=refresh;}
    }
    Config load()throws Exception{
        byte[] bytes=vault.read("oauth");if(bytes==null)return null;
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=1)throw new IOException("invalid_oauth_record");
            Config config=new Config(in.readUTF(),in.readUTF(),in.readUTF());
            if(in.read()!=-1||config.refresh.length()<8||config.refresh.length()>4096)throw new IOException("invalid_oauth_record");
            return config;
        }finally{Arrays.fill(bytes,(byte)0);}
    }
    void save(String clientId,String clientSecret,String refresh)throws Exception{
        new GoogleDeviceAuthorization(clientId,clientSecret);
        if(refresh==null||refresh.length()<8||refresh.length()>4096)throw new IOException("invalid_refresh");
        ByteArrayOutputStream raw=new ByteArrayOutputStream();byte[] bytes=null;
        try{
            try(DataOutputStream out=new DataOutputStream(raw)){
                out.writeInt(1);out.writeUTF(clientId);out.writeUTF(clientSecret);out.writeUTF(refresh);out.flush();bytes=raw.toByteArray();
            }
            vault.write("oauth",bytes);
        }finally{if(bytes!=null)Arrays.fill(bytes,(byte)0);}
    }
    void clear(){vault.delete("oauth");}
}
