package com.liskovsoft.leankeyboard.backup;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import com.liskovsoft.leankeyboard.ime.LocalWordStore;
import java.util.Arrays;
import java.security.MessageDigest;

/** Serialized local/manual/daily entry points. No caller here runs from keystrokes. */
public final class DictionaryBackupRuntime {
    private static final Object LOCK=new Object();
    public static final String PREFS="mlean_dictionary_backup";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);}
    public static boolean supported(){return Build.VERSION.SDK_INT>=26;}
    public static boolean autoEnabled(Context c){return supported()&&prefs(c).getBoolean("daily",false);}
    public static long lastSuccessful(Context c){
        if(!supported())return 0;
        synchronized(LOCK){
            try(DictionaryBackupCoordinator.State state=new AndroidDictionaryBackupLocal(c).load()){
                return state==null?prefs(c).getLong("last_disconnected_success",0):state.lastSuccessMillis;
            }catch(Exception e){return 0;}
        }
    }
    private static DictionaryBackupSource source(Context c){
        return new DictionaryBackupSource(){
            public byte[] snapshot(){return LocalWordStore.get(c).snapshot();}
            public boolean restore(byte[] candidate,byte[] expected){return LocalWordStore.get(c).restore(candidate,expected);}
        };
    }
    private static DictionaryBackupCoordinator coordinator(Context c)throws Exception{
        BackupOAuthRecord config=new AndroidDictionaryBackupOAuth(c).load();
        if(config==null)throw new IllegalStateException("not_configured");
        // Refresh only after the coordinator has determined that network is required.
        DictionaryBackupCoordinator.Remote remote=new DictionaryBackupCoordinator.Remote(){
            DictionaryBackupCoordinator.Remote delegate;
            private DictionaryBackupCoordinator.Remote drive()throws Exception{
                if(delegate==null){
                    String access=new GoogleDeviceAuthorization(config.clientId,config.clientSecret,config.scope).accessToken(config.refresh);
                    delegate=GoogleDeviceAuthorization.LEGACY_SCOPE.equals(config.scope)?
                            new GoogleDriveAppData(access):new GoogleDriveVisibleBackup(access);
                }
                return delegate;
            }
            public String latest()throws Exception{return drive().latest();}
            public byte[] read(String id)throws Exception{return drive().read(id);}
            public String create(byte[] bytes)throws Exception{return drive().create(bytes);}
        };
        return new DictionaryBackupCoordinator(source(c),new AndroidDictionaryBackupLocal(c),remote);
    }
    public static boolean hasOAuth(Context c){
        if(!supported())return false;
        synchronized(LOCK){try{return new AndroidDictionaryBackupOAuth(c).load()!=null;}catch(Exception e){return false;}}
    }
    /** Only after successful explicit device-code authorization. Old account metadata cannot be reused silently. */
    public static boolean saveAuthorization(Context c,String clientId,String secret,String refresh){
        if(!supported())return false;
        synchronized(LOCK){
            try{
                new AndroidDictionaryBackupOAuth(c).save(clientId,secret,refresh);
                new AndroidDictionaryBackupLocal(c).clear();
                prefs(c).edit().putBoolean("daily",false).remove("last_disconnected_success").commit();
                DictionaryBackupJob.cancel(c);
                return true;
            }catch(Exception e){return false;}
        }
    }
    public static DictionaryBackupCoordinator.Outcome initialize(Context c,char[] pass,DictionaryBackupCoordinator.Cancel stop){
        synchronized(LOCK){
            try{return coordinator(c).initialize(pass,stop);}
            catch(Exception e){return DictionaryBackupCoordinator.Outcome.NOT_CONFIGURED;}
            finally{if(pass!=null)Arrays.fill(pass,'\0');}
        }
    }
    public static DictionaryBackupCoordinator.Outcome restore(Context c,char[] pass,boolean confirmed,DictionaryBackupCoordinator.Cancel stop){
        synchronized(LOCK){
            try{return coordinator(c).restore(pass,confirmed,System.currentTimeMillis(),stop);}
            catch(Exception e){return DictionaryBackupCoordinator.Outcome.NOT_CONFIGURED;}
            finally{if(pass!=null)Arrays.fill(pass,'\0');}
        }
    }
    public static DictionaryBackupCoordinator.Outcome sync(Context c,boolean manual,DictionaryBackupCoordinator.Cancel stop){
        synchronized(LOCK){
            if(!supported()||(!manual&&!autoEnabled(c)))return DictionaryBackupCoordinator.Outcome.NOT_CONFIGURED;
            long now=System.currentTimeMillis();
            if(!manual){
                long prior=prefs(c).getLong("last_auto_check",0);
                if(prior>0&&(now<prior||now-prior<24L*60L*60L*1000L))return DictionaryBackupCoordinator.Outcome.UNCHANGED;
                if(stop.cancelled())return DictionaryBackupCoordinator.Outcome.CANCELLED;
                if(!prefs(c).edit().putLong("last_auto_check",now).commit())return DictionaryBackupCoordinator.Outcome.FAILED;
            }
            try{return coordinator(c).sync(manual,now,stop);}
            catch(Exception e){return DictionaryBackupCoordinator.Outcome.NOT_CONFIGURED;}
        }
    }
    /** Local disconnect only: no Google revocation, cloud deletion, or dictionary mutation. */
    public static boolean disconnect(Context c){
        if(!supported())return false;
        synchronized(LOCK){
            boolean saved=prefs(c).edit().putBoolean("daily",false).commit();
            DictionaryBackupJob.cancel(c);
            try{
                AndroidDictionaryBackupLocal local=new AndroidDictionaryBackupLocal(c);
                try(DictionaryBackupCoordinator.State state=local.load()){
                    if(state!=null&&state.lastSuccessMillis>0)
                        saved=prefs(c).edit().putLong("last_disconnected_success",state.lastSuccessMillis).commit()&&saved;
                }catch(Exception ignored){} // Still allow removing corrupt/unreadable local credentials.
                AndroidDictionaryBackupOAuth oauth=new AndroidDictionaryBackupOAuth(c);
                oauth.clear();local.clear();
                return saved&&oauth.load()==null&&local.load()==null;
            }catch(Exception e){return false;}
        }
    }
    public static boolean setDaily(Context c,boolean enabled){
        synchronized(LOCK){
            if(!supported())return false;
            if(enabled){
                try(DictionaryBackupCoordinator.State state=new AndroidDictionaryBackupLocal(c).load()){
                    if(state==null||!hasOAuth(c))return false;
                    if(!prefs(c).edit().putBoolean("daily",true).commit())return false;
                    if(DictionaryBackupJob.schedule(c))return true;
                    prefs(c).edit().putBoolean("daily",false).commit();return false;
                }catch(Exception e){return false;}
            }
            boolean saved=prefs(c).edit().putBoolean("daily",false).commit();
            DictionaryBackupJob.cancel(c);return saved;
        }
    }
}
