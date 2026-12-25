package com.liskovsoft.leankeyboard.backup;

import android.content.Context;
import java.io.*;
import java.util.Arrays;

/** One AtomicFile record for last acknowledged remote generation, local hash, date and wrapped recovery key. */
final class AndroidDictionaryBackupLocal implements DictionaryBackupCoordinator.Local {
    private final AndroidBackupSecrets vault;
    AndroidDictionaryBackupLocal(Context context){vault=new AndroidBackupSecrets(context);}
    @Override public DictionaryBackupCoordinator.State load()throws Exception{
        byte[] bytes=vault.read("state");
        if(bytes==null)return null;
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=1)throw new IOException("invalid_backup_state");
            String id=in.readUTF();long last=in.readLong();
            int len=in.readInt();
            if(len!=0&&len!=32)throw new IOException("invalid_backup_digest");
            byte[] hash=len==0?null:new byte[32];if(hash!=null)in.readFully(hash);
            byte[] key=new byte[48];in.readFully(key);
            if(in.read()!=-1||(!id.isEmpty()&&!id.matches("[A-Za-z0-9_-]{1,200}"))||
                (id.isEmpty()!=(hash==null))||last<0)throw new IOException("invalid_backup_state");
            try{return new DictionaryBackupCoordinator.State(id.isEmpty()?null:id,hash,last,
                DictionaryBackupCrypto.Key.fromWrappedPayload(key));}
            finally{Arrays.fill(key,(byte)0);if(hash!=null)Arrays.fill(hash,(byte)0);}
        }finally{Arrays.fill(bytes,(byte)0);}
    }
    @Override public void save(DictionaryBackupCoordinator.State state)throws Exception{
        byte[] key=state.key.wrappedPayload();byte[] bytes=null;
        try{
            ByteArrayOutputStream raw=new ByteArrayOutputStream();
            try(DataOutputStream out=new DataOutputStream(raw)){
                out.writeInt(1);out.writeUTF(state.remoteId==null?"":state.remoteId);
                out.writeLong(state.lastSuccessMillis);
                out.writeInt(state.digest==null?0:state.digest.length);
                if(state.digest!=null)out.write(state.digest);
                out.write(key);out.flush();bytes=raw.toByteArray();
            }
            vault.write("state",bytes);
        }finally{Arrays.fill(key,(byte)0);if(bytes!=null)Arrays.fill(bytes,(byte)0);}
    }
    void clear(){vault.delete("state");}
}
