package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

final class RelayIdentity {
    private static final SecureRandom RANDOM = new SecureRandom();
    final String deviceSecret, controllerSecret, deviceId, controllerHash;
    private final SharedPreferences prefs;
    private RelayIdentity(SharedPreferences prefs, String device, String controller) {
        this.prefs = prefs; deviceSecret=device; controllerSecret=controller;
        deviceId=hash(device); controllerHash=hash(controller);
    }
    static synchronized RelayIdentity get(Context context) {
        SharedPreferences prefs=context.getSharedPreferences("keyboard_relay",Context.MODE_PRIVATE);
        String device=prefs.getString("device",null), controller=prefs.getString("controller",null);
        if (!valid(device)||!valid(controller)) {
            device=random(32); controller=random(32);
            if(!prefs.edit().putString("device",device).putString("controller",controller).putBoolean("paired",false).commit())
                throw new IllegalStateException("credentials_unavailable");
        }
        return new RelayIdentity(prefs,device,controller);
    }
    boolean isPaired(){return prefs.getBoolean("paired",false);}
    void paired(){prefs.edit().putBoolean("paired",true).apply();}
    String pairingUrl(){
        return "https://m-lean-keyboard-relay.modernnova8.chatgpt.site/#device="+deviceId+"&key="+controllerSecret;
    }
    static String random(int bytes){byte[] data=new byte[bytes];RANDOM.nextBytes(data);return hex(data);}
    static String hash(String value){
        try{return hex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e){throw new IllegalStateException("crypto_unavailable");}
    }
    private static boolean valid(String s){return s!=null&&s.matches("[a-f0-9]{64}");}
    private static String hex(byte[] data){
        char[] chars=new char[data.length*2]; String digits="0123456789abcdef";
        for(int i=0;i<data.length;i++){int n=data[i]&255;chars[2*i]=digits.charAt(n>>>4);chars[2*i+1]=digits.charAt(n&15);}
        return new String(chars);
    }
}
