package com.liskovsoft.leankeyboard.backup;

import org.json.JSONObject;
import java.net.URLEncoder;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;

/** TV device authorization: UI explicitly initiates and shows the user code. Poll at Google's interval only. */
public final class GoogleDeviceAuthorization {
    public static final String SCOPE="https://www.googleapis.com/auth/drive.file";
    static final String LEGACY_SCOPE="https://www.googleapis.com/auth/drive.appdata";
    private static final Map<String,String> FORM=Collections.singletonMap("Content-Type","application/x-www-form-urlencoded");
    private final GoogleBackupHttp.Transport http;
    private final String clientId,clientSecret,scope;
    public GoogleDeviceAuthorization(String clientId,String clientSecret){this(clientId,clientSecret,SCOPE,GoogleBackupHttp.LIVE);}
    GoogleDeviceAuthorization(String clientId,String clientSecret,String scope){this(clientId,clientSecret,scope,GoogleBackupHttp.LIVE);}
    GoogleDeviceAuthorization(String clientId,String clientSecret,GoogleBackupHttp.Transport http){this(clientId,clientSecret,SCOPE,http);}
    GoogleDeviceAuthorization(String clientId,String clientSecret,String scope,GoogleBackupHttp.Transport http){
        if(clientId==null||!clientId.matches("[A-Za-z0-9_.-]{8,256}\\.apps\\.googleusercontent\\.com")||
           clientSecret==null||clientSecret.length()<8||clientSecret.length()>256)throw new IllegalArgumentException("invalid_oauth_client");
        if(!SCOPE.equals(scope)&&!LEGACY_SCOPE.equals(scope))throw new IllegalArgumentException("invalid_oauth_scope");
        this.clientId=clientId;this.clientSecret=clientSecret;this.scope=scope;this.http=http;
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
    public enum Failure{OTHER,INVALID_SCOPE,INVALID_CLIENT,DENIED,EXPIRED,QUOTA,NETWORK,INVALID_RESPONSE}
    public static final class AuthorizationFailure extends Exception {
        public final Failure failure;
        public final int httpStatus;
        AuthorizationFailure(Failure failure,int httpStatus){
            super(failure.name());this.failure=failure;this.httpStatus=httpStatus;
        }
    }
    public static final class Poll {
        public final Status status;
        public final String refreshToken;
        public final Failure failure;
        public final int httpStatus;
        private Poll(Status status,String token){this(status,token,Failure.OTHER,0);}
        private Poll(Status status,String token,Failure failure,int httpStatus){
            this.status=status;this.refreshToken=token;this.failure=failure;this.httpStatus=httpStatus;
        }
    }
    private static Failure replyFailure(GoogleBackupHttp.Reply reply){
        if(reply.code==429)return Failure.QUOTA;
        try{
            JSONObject response=json(reply);
            String error=response.optString("error",response.optString("error_code"));
            switch(error){
                case "invalid_scope":return Failure.INVALID_SCOPE;
                case "invalid_client":case "unauthorized_client":return Failure.INVALID_CLIENT;
                case "access_denied":case "org_internal":case "admin_policy_enforced":return Failure.DENIED;
                case "expired_token":case "invalid_grant":return Failure.EXPIRED;
                case "rate_limit_exceeded":case "slow_down":return Failure.QUOTA;
                default:return Failure.OTHER;
            }
        }catch(Exception ignored){return Failure.OTHER;}
    }
    /** Google permits printable, case-sensitive codes. Display verbatim, only a trusted HTTPS Google URL. */
    private static boolean verificationUrl(String value){
        if(value==null||value.length()>128)return false;
        try{
            URI uri=new URI(value);
            String host=uri.getHost(),path=uri.getPath();
            return "https".equals(uri.getScheme())&&
                ("www.google.com".equals(host)||"google.com".equals(host)||"accounts.google.com".equals(host))&&
                ("/device".equals(path)||"/device/".equals(path))&&uri.getUserInfo()==null&&
                (uri.getPort()==-1||uri.getPort()==443)&&uri.getRawQuery()==null&&uri.getRawFragment()==null;
        }catch(Exception e){return false;}
    }
    private static boolean userCode(String value){
        if(value==null||value.isEmpty()||value.length()>32||value.trim().isEmpty())return false;
        for(int i=0;i<value.length();i++)if(value.charAt(i)<32||value.charAt(i)>126)return false;
        return true;
    }
    public Session begin(long elapsedNow)throws AuthorizationFailure{
        GoogleBackupHttp.Reply r;
        try{r=post("https://oauth2.googleapis.com/device/code","client_id",clientId,"scope",scope);}
        catch(Exception e){throw new AuthorizationFailure(Failure.NETWORK,0);}
        if(r.code!=200)throw new AuthorizationFailure(replyFailure(r),r.code);
        try{
            JSONObject j=json(r);
            String verify=j.optString("verification_url"),user=j.optString("user_code"),device=j.optString("device_code");
            long expires=j.optLong("expires_in"),interval=j.optLong("interval",5);
            if(!verificationUrl(verify)||!userCode(user)||device.length()<8||device.length()>2048||
                    expires<1||expires>3600||interval<1||interval>60)
                throw new AuthorizationFailure(Failure.INVALID_RESPONSE,200);
            return new Session(user,verify,device,elapsedNow+expires*1000,elapsedNow+interval*1000,interval*1000);
        }catch(AuthorizationFailure e){throw e;}
        catch(Exception e){throw new AuthorizationFailure(Failure.INVALID_RESPONSE,200);}
    }
    public synchronized Poll poll(Session s,long elapsedNow){
        if(s.done||elapsedNow>=s.expiresAt){s.done=true;return new Poll(Status.EXPIRED,null,Failure.EXPIRED,0);}
        if(elapsedNow<s.nextPoll)return new Poll(Status.WAIT,null);
        s.nextPoll=elapsedNow+s.interval;
        GoogleBackupHttp.Reply r;
        try{
            r=post("https://oauth2.googleapis.com/token","client_id",clientId,"client_secret",clientSecret,
                "device_code",s.deviceCode,"grant_type","urn:ietf:params:oauth:grant-type:device_code");
        }catch(Exception e){s.done=true;return new Poll(Status.FAILED,null,Failure.NETWORK,0);}
        try{
            JSONObject j=json(r);
            if(r.code==200){
                String token=j.optString("refresh_token"),scope=j.optString("scope");
                s.done=true;
                if(token.length()<8||token.length()>4096)return new Poll(Status.FAILED,null,Failure.INVALID_RESPONSE,r.code);
                if(!this.scope.equals(scope))return new Poll(Status.FAILED,null,Failure.INVALID_SCOPE,r.code);
                return new Poll(Status.AUTHORIZED,token);
            }
            switch(j.optString("error")){
                case "authorization_pending":return new Poll(Status.PENDING,null);
                case "slow_down":s.interval+=5000;s.nextPoll=elapsedNow+s.interval;return new Poll(Status.SLOW_DOWN,null);
                case "access_denied":s.done=true;return new Poll(Status.DENIED,null,Failure.DENIED,r.code);
                case "expired_token":s.done=true;return new Poll(Status.EXPIRED,null,Failure.EXPIRED,r.code);
                default:s.done=true;return new Poll(Status.FAILED,null,replyFailure(r),r.code);
            }
        }catch(Exception e){s.done=true;return new Poll(Status.FAILED,null,Failure.INVALID_RESPONSE,r.code);}
    }
    /** Access token in memory only; caller wraps refresh token locally. */
    public String accessToken(String refresh)throws Exception{
        if(refresh==null||refresh.length()<8||refresh.length()>4096)throw new IllegalArgumentException("invalid_refresh_token");
        GoogleBackupHttp.Reply r=post("https://oauth2.googleapis.com/token","client_id",clientId,"client_secret",clientSecret,
            "refresh_token",refresh,"grant_type","refresh_token");
        if(r.code!=200)throw new IllegalStateException("reauthorization_required");
        JSONObject j=json(r);
        String scope=j.optString("scope",this.scope),token=j.optString("access_token");
        if(!this.scope.equals(scope)||!"Bearer".equalsIgnoreCase(j.optString("token_type"))||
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
