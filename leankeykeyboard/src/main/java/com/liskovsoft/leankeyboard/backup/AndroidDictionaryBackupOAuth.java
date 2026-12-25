package com.liskovsoft.leankeyboard.backup;

import android.content.Context;
import java.io.*;
import java.util.Arrays;

/** OAuth client identity and refresh token are wrapped at rest. User tokens are never built into APK. */
final class AndroidDictionaryBackupOAuth {
    private final AndroidBackupSecrets vault;
    AndroidDictionaryBackupOAuth(Context context){vault=new AndroidBackupSecrets(context);}
    BackupOAuthRecord load()throws Exception{
        byte[] bytes=vault.read("oauth");if(bytes==null)return null;
        try{return BackupOAuthRecord.decode(bytes);}
        finally{Arrays.fill(bytes,(byte)0);}
    }
    void save(String clientId,String clientSecret,String refresh)throws Exception{
        byte[] bytes=new BackupOAuthRecord(clientId,clientSecret,refresh,GoogleDeviceAuthorization.SCOPE).encode();
        try{vault.write("oauth",bytes);}
        finally{Arrays.fill(bytes,(byte)0);}
    }
    void clear(){vault.delete("oauth");}
}
