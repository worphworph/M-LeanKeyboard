package com.liskovsoft.leankeyboard.backup;

import org.json.JSONObject;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

/** TV device authorization: UI explicitly initiates and shows the user code. Poll at Google's interval only. */
public final class GoogleDeviceAuthorization {
    public static final String SCOPE="https://www.googleapis.com/auth/drive.appdata";
    private static final Map<String,String> FORM=Collections.singletonMap("Content-Type","application/x-www-form-urlencoded");
    private final GoogleBackupHttp.Transport http;
    private final String clientId,clientSecret;
    public GoogleDeviceAuthorization(String clientId,String clientSecret){this(clientId,clientSecret,GoogleBackupHttp.LIVE);}
    GoogleDeviceAuthorization(String clientId,String clientSecret,GoogleBackupHttp.Transport http){
        if(clientId==null||!clientId.matches("[A-Za-z0-9_.-]{8,256}\\.apps\\.googleusercontent\\.com")||
           clientSecret==null||clientSecret.length()<8||clientSecret.length()>256)throw new IllegalArgumentException("invalid_oauth_client");
        this.clientId=clientId;this.clientSecret=clientSecret;this.http=http;
    }
    public static final class Session {
        public final String userCode,verificationUrl;
        private final String deviceCode;
        private final long expiresAt;
        private long nextPoll,interval;
        private volatile boolean done;
        private Session(String userCode,String verificationUrl,String deviceCode,long expiresAt,long nextPoll,long interval){
            this.userCode=userCode;this.verificationUrl=verificationUrl;this.deviceCode=deviceCode;
            this.expiresAt=expiresAt;this.nextPoll=nextPoll;this.interval=interval;
        }
        public long nextPollMillis(){return nextPoll;}
        public void cancel(){done=true;}
    }
    public enum Status{WAIT,PENDING,SLOW_DOWN,AUTHORIZED,DENIED,EXPIRED,FAILED}
    public static final class Poll {
        public final Status status;
        public final String refreshToken;
        private Poll(Status status,String token){this.status=status;this.refreshToken=token;}
    }
    public Session begin(long elapsedNow)throws Exception{
        GoogleBackupHttp.Reply r=post("https://oauth2.googleapis.com/device/code","client_id",clientId,"scope",SCOPE);
        if(r.code!=200)throw new IllegalStateException("device_authorization_failed");
        JSONObject j=json(r);
        String verify=j.optString("verification_url");
        if(!("https://www.google.com/device".equals(verify)||"https://google.com/device".equals(verify)))
            throw new IllegalStateException("invalid_verification_url");
        String user=j.optString("user_code"),device=j.optString("device_code");
        long expires=j.optLong("expires_in"),interval=j.optLong("interval",5);
        if(!user.matches("[A-Za-z0-9-]{4,32}")||device.length()<8||device.length()>2048||
            expires<1||expires>3600||interval<1||interval>60)throw new IllegalStateException("invalid_device_response");
        return new Session(user,verify,device,elapsedNow+expires*1000,elapsedNow+interval*1000,interval*1000);
    }
    public synchronized Poll poll(Session s,long elapsedNow){
        if(s.done||elapsedNow>=s.expiresAt){s.done=true;return new Poll(Status.EXPIRED,null);}
        if(elapsedNow<s.nextPoll)return new Poll(Status.WAIT,null);
        s.nextPoll=elapsedNow+s.interval;
        try{
            GoogleBackupHttp.Reply r=post("https://oauth2.googleapis.com/token","client_id",clientId,"client_secret",clientSecret,
                "device_code",s.deviceCode,"grant_type","urn:ietf:params:oauth:grant-type:device_code");
            JSONObject j=json(r);
            if(r.code==200){
                String token=j.optString("refresh_token"),scope=j.optString("scope");
                s.done=true;
                if(token.length()<8||token.length()>4096||!SCOPE.equals(scope))return new Poll(Status.FAILED,null);
                return new Poll(Status.AUTHORIZED,token);
            }
            switch(j.optString("error")){
                case "authorization_pending":return new Poll(Status.PENDING,null);
                case "slow_down":s.interval+=5000;s.nextPoll=elapsedNow+s.interval;return new Poll(Status.SLOW_DOWN,null);
                case "access_denied":s.done=true;return new Poll(Status.DENIED,null);
                case "expired_token":s.done=true;return new Poll(Status.EXPIRED,null);
                default:s.done=true;return new Poll(Status.FAILED,null);
            }
        }catch(Exception e){s.done=true;return new Poll(Status.FAILED,null);}
    }
    /** Access token in memory only; caller wraps refresh token locally. */
    public String accessToken(String refresh)throws Exception{
        if(refresh==null||refresh.length()<8||refresh.length()>4096)throw new IllegalArgumentException("invalid_refresh_token");
        GoogleBackupHttp.Reply r=post("https://oauth2.googleapis.com/token","client_id",clientId,"client_secret",clientSecret,
            "refresh_token",refresh,"grant_type","refresh_token");
        if(r.code!=200)throw new IllegalStateException("reauthorization_required");
        JSONObject j=json(r);
        String scope=j.optString("scope",SCOPE),token=j.optString("access_token");
        if(!SCOPE.equals(scope)||!"Bearer".equalsIgnoreCase(j.optString("token_type"))||
            !token.matches("[A-Za-z0-9._~+/-]{8,4096}={0,2}"))throw new IllegalStateException("invalid_access_token");
        return token;
    }
    private GoogleBackupHttp.Reply post(String url,String...pairs)throws Exception{
        StringBuilder form=new StringBuilder();
        for(int i=0;i<pairs.length;i+=2){
            if(i>0)form.append('&');
            form.append(URLEncoder.encode(pairs[i],"UTF-8")).append('=').append(URLEncoder.encode(pairs[i+1],"UTF-8"));
        }
        return http.call("POST",url,FORM,form.toString().getBytes(StandardCharsets.UTF_8),32768);
    }
    private static JSONObject json(GoogleBackupHttp.Reply r)throws Exception{
        return new JSONObject(new String(r.bytes,StandardCharsets.UTF_8));
    }
}
