package com.liskovsoft.leankeyboard.ime;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Private noBackup marker: timestamp plus digest, never raw clipboard text. */
final class SystemClipboardFingerprint {
    static String of(long timestamp,String text){
        if(text==null||text.isEmpty()||text.length()>16384)return null;
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            digest.update(Long.toString(timestamp).getBytes(StandardCharsets.US_ASCII));
            digest.update((byte)0);
            // UTF-16LE matches the actual Java text, including isolated surrogates.
            for(int i=0;i<text.length();i++){char c=text.charAt(i);digest.update((byte)c);digest.update((byte)(c>>>8));}
            StringBuilder out=new StringBuilder(64);
            for(byte b:digest.digest()){int v=b&255;out.append(Character.forDigit(v>>>4,16)).append(Character.forDigit(v&15,16));}
            return out.toString();
        }catch(java.security.NoSuchAlgorithmException impossible){return null;}
    }
}
