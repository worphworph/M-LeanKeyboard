package com.liskovsoft.leankeyboard.backup;

import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.nio.ByteBuffer;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** App-private local wrapping only. Recovery key/passphrase portability is independent of this Keystore. */
final class AndroidBackupSecrets {
    private static final String ALIAS="mlean.dictionary.backup.wrap.v1";
    private static final int MAX=16384;
    private final File dir;
    AndroidBackupSecrets(Context context){
        if(Build.VERSION.SDK_INT<26)throw new IllegalStateException("backup_requires_android_8");
        dir=new File(context.getNoBackupFilesDir(),"dictionary-backup");
    }
    private SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }
    private AtomicFile file(String name){
        if(!name.equals("state")&&!name.equals("oauth"))throw new IllegalArgumentException("invalid_secret_record");
        return new AtomicFile(new File(dir,name));
    }
    synchronized byte[] read(String name)throws Exception{
        AtomicFile f=file(name);
        if(!f.getBaseFile().exists()&&!new File(f.getBaseFile().getPath()+".bak").exists())return null;
        byte[] encrypted;
        try(FileInputStream in=f.openRead()){
            long size=in.getChannel().size();
            if(size<29||size>MAX)throw new IOException("invalid_wrapped_record");
            encrypted=new byte[(int)size];new DataInputStream(in).readFully(encrypted);
        }
        ByteBuffer b=ByteBuffer.wrap(encrypted);
        if(b.get()!=1)throw new IOException("invalid_wrapped_version");
        byte[] nonce=new byte[12];b.get(nonce);
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,nonce));
        cipher.updateAAD(name.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        return cipher.doFinal(encrypted,13,encrypted.length-13);
    }
    synchronized void write(String name,byte[] plaintext)throws Exception{
        if(plaintext==null||plaintext.length<1||plaintext.length>MAX-29)throw new IOException("invalid_secret_size");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("private_storage_unavailable");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key());
        cipher.updateAAD(name.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        byte[] nonce=cipher.getIV();
        if(nonce.length!=12)throw new IOException("invalid_wrap_nonce");
        byte[] encrypted=cipher.doFinal(plaintext);
        AtomicFile f=file(name);FileOutputStream out=f.startWrite();
        try{out.write(1);out.write(nonce);out.write(encrypted);f.finishWrite(out);}
        catch(Exception e){f.failWrite(out);throw e;}
    }
    synchronized void delete(String name){file(name).delete();}
}
