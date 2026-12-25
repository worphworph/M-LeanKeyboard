package com.liskovsoft.leankeyboard.ime;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import com.liskovsoft.leankeykeyboard.R;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Persistent clipboard-only receiver. Never commits into an editor. */
public final class ClipboardRelayService extends Service {
    private static final String CHANNEL="mlean_clipboard";
    private static final int NOTIFICATION=204;
    private final Handler main=new Handler(Looper.getMainLooper());
    private RelayReceiver receiver;
    private final ClipboardReceiptNotice notices=new ClipboardReceiptNotice();
    private boolean preparing, stopped;
    private static volatile String status="offline";
    private final Runnable check=new Runnable(){
        @Override public void run(){
            if(stopped)return;
            if(!eligible(ClipboardRelayService.this,preparing)){stopSelf();return;}
            connect();
            main.postDelayed(this,5000);
        }
    };
    public static String status(){return status;}
    public static boolean enabled(Context c){return c.getSharedPreferences("keyboard_relay",MODE_PRIVATE).getBoolean("clipboard_enabled",true);}
    public static void setEnabled(Context c,boolean enabled){
        c.getSharedPreferences("keyboard_relay",MODE_PRIVATE).edit().putBoolean("clipboard_enabled",enabled).apply();
        if(enabled)ensureStarted(c,false);else c.stopService(new Intent(c,ClipboardRelayService.class));
    }
    private static boolean defaultIme(Context c){
        String id=Settings.Secure.getString(c.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
        return id!=null&&id.startsWith(c.getPackageName()+"/");
    }
    private static boolean eligible(Context c,boolean preparing){
        try{return enabled(c)&&defaultIme(c)&&(preparing||RelayIdentity.get(c).isPaired());}
        catch(RuntimeException ignored){return false;}
    }
    public static void ensureStarted(Context c,boolean preparing){
        if(!eligible(c,preparing))return;
        try{
            Intent i=new Intent(c,ClipboardRelayService.class).putExtra("preparing",preparing);
            if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i);else c.startService(i);
        }catch(RuntimeException ignored){status="offline";}
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&intent.getBooleanExtra("preparing",false))preparing=true;
        try{if(RelayIdentity.get(this).isPaired())preparing=false;}
        catch(RuntimeException ignored){stopSelf();return START_NOT_STICKY;}
        if(!eligible(this,preparing)){stopSelf();return START_NOT_STICKY;}
        try{startForeground(NOTIFICATION,notification());}
        catch(RuntimeException ignored){stopSelf();return START_NOT_STICKY;}
        ClipboardHistoryObserver.attachReceiver(this);
        main.removeCallbacks(check);main.post(check);
        return START_STICKY;
    }
    boolean clipboardObserverEligible(){return !stopped&&eligible(this,false);}
    private Notification notification(){
        NotificationManager nm=(NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(CHANNEL,getString(R.string.clipboard_remote_title),NotificationManager.IMPORTANCE_LOW));
        Intent settings=new Intent(this,RelayPairActivity.class);
        int flags=PendingIntent.FLAG_UPDATE_CURRENT;
        if(Build.VERSION.SDK_INT>=23)flags|=PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi=PendingIntent.getActivity(this,0,settings,flags);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_menu_save).setContentTitle(getString(R.string.clipboard_remote_title))
                .setContentText(getString(R.string.clipboard_remote_desc)).setOngoing(true).setContentIntent(pi).build();
    }
    private void connect(){
        if(receiver!=null)return;
        try{
            RelayIdentity identity=RelayIdentity.get(this);status="connecting";
            receiver=new RelayReceiver(identity,true,new RelayReceiver.Target(){
                public boolean available(){return !stopped&&eligible(ClipboardRelayService.this,false);}
                public RelayReceiver.Outcome apply(String messageId,String text){return handle(messageId,text);}
            },state->{
                if(stopped)return;
                status=state;
                if("error".equals(state)||"expired".equals(state)){
                    if(receiver!=null)receiver.close();receiver=null;
                }
            });
            receiver.start();
        }catch(RuntimeException ignored){status="error";}
    }
    private static RelayReceiver.Outcome state(String s,JSONObject detail){return new RelayReceiver.Outcome(s,detail);}
    private static RelayReceiver.Outcome reject(){return RelayReceiver.Outcome.of("rejected");}
    private static RelayReceiver.Outcome ok(JSONObject detail){return state("inserted",detail);}
    private static ClipboardHistory.Entry find(ClipboardHistory history,String id){
        for(ClipboardHistory.Entry entry:history.snapshot())
            if(RelayIdentity.hash(entry.text).equals(id))return entry;
        return null;
    }
    private void showReceivedNotice(String messageId, boolean copied, boolean historyRequested, boolean remembered){
        if(!notices.claim(messageId,copied))return;
        // A system text Toast is non-interactive; it does not reveal clipboard content.
        // Display failures (including system toast restrictions) never change the receipt.
        try{android.widget.Toast.makeText(getApplicationContext(),
                historyRequested&&!remembered?R.string.clipboard_remote_not_remembered:R.string.clipboard_remote_received,
                android.widget.Toast.LENGTH_SHORT).show();}
        catch(RuntimeException ignored){}
    }
    private RelayReceiver.Outcome handle(String messageId,String envelope){
        boolean attempted=false;
        try{
            JSONObject cmd=new JSONObject(envelope);
            String op=cmd.optString("op");
            ClipboardHistory history=ClipboardHistory.get(this);
            JSONObject detail=new JSONObject();
            if("write".equals(op)){
                String text=cmd.optString("text",null);
                if(!ClipboardHistory.valid(text))return reject();
                ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                if(cm==null)return reject();
                attempted=true;
                ClipData clip=ClipData.newPlainText("",text);
                if(!cmd.optBoolean("remember",true)&&Build.VERSION.SDK_INT>=24){
                    android.os.PersistableBundle extras=new android.os.PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extras);
                }
                cm.setPrimaryClip(clip);
                // Confirm system clipboard independently of history, as Android can refuse writes.
                ClipData saved=cm.getPrimaryClip();
                boolean same=saved!=null&&saved.getItemCount()>0&&text.contentEquals(saved.getItemAt(0).getText()==null?"":saved.getItemAt(0).getText());
                if(!same)return state("uncertain",detail.put("copied",false));
                boolean historyRequested=cmd.optBoolean("remember",true);
                boolean recorded=false;
                if(historyRequested){try{recorded=history.record(text);}catch(RuntimeException ignored){}}
                if(recorded)TvBridgeClipboardImport.markOrdinaryAlreadyRemembered(this,saved);
                RelayReceiver.Outcome result=ok(detail.put("copied",true).put("remembered",recorded));
                showReceivedNotice(messageId,true,historyRequested,recorded);
                return result;
            }
            if("history_list".equals(op)){
                JSONArray items=new JSONArray();
                List<ClipboardHistory.Entry> entries=history.snapshot();
                for(ClipboardHistory.Entry e:entries){
                    String preview=e.text.substring(0,Math.min(96,e.text.length())).replaceAll("[\\p{Cntrl}]"," ");
                    items.put(new JSONObject().put("id",RelayIdentity.hash(e.text)).put("preview",preview).put("pinned",e.pinned).put("length",e.text.length()));
                }
                return ok(detail.put("items",items));
            }
            ClipboardHistory.Entry entry=find(history,cmd.optString("id"));
            if(entry==null)return reject();
            if("history_get".equals(op)){
                // Limit reply, avoid oversized UTF-8 receipt. Fetch in explicit chunks.
                int offset=cmd.optInt("offset",0);
                if(offset<0||offset>entry.text.length())return reject();
                int end=Math.min(entry.text.length(),offset+3000);
                if(end<entry.text.length()&&end>offset&&Character.isHighSurrogate(entry.text.charAt(end-1)))end--;
                return ok(detail.put("text",entry.text.substring(offset,end)).put("offset",offset).put("next",end).put("length",entry.text.length()));
            }
            attempted=true;
            if("history_pin".equals(op))return history.setPinned(entry.text,cmd.optBoolean("pinned",true))?ok(detail):reject();
            if("history_edit".equals(op)){
                String text=cmd.optString("text",null);
                if(!history.replace(entry.text,text))return reject();
                return ok(detail.put("id",RelayIdentity.hash(text)));
            }
            if("history_delete".equals(op))return history.remove(entry.text)?ok(detail):reject();
            return reject();
        }catch(Exception e){return RelayReceiver.Outcome.of(attempted?"uncertain":"rejected");}
    }
    @Override public void onDestroy(){
        stopped=true;ClipboardHistoryObserver.detachReceiver(this);main.removeCallbacks(check);if(receiver!=null)receiver.close();receiver=null;status="offline";
        stopForeground(true);super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
