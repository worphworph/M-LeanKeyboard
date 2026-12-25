package com.liskovsoft.leankeyboard.backup;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import com.liskovsoft.leankeykeyboard.R;
import java.text.DateFormat;
import java.util.Date;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Explicit TV settings only. Never opens account pages or sends a dictionary automatically during setup. */
public final class DictionaryBackupActivity extends Activity {
    private final Handler main=new Handler(android.os.Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile boolean stopped;
    private boolean busy,updatingDaily;
    private LinearLayout rows;
    private TextView status,code,last,connection;
    private EditText recovery,recoveryConfirm;
    private CheckBox daily;
    private Button connect,create,restore,sync,disconnect;
    private GoogleDeviceAuthorization.Session session;
    private GoogleDeviceAuthorization authorization;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        setTitle(R.string.dictionary_backup_title);
        ScrollView scroll=new ScrollView(this);rows=new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);rows.setPadding(dp(24),dp(16),dp(24),dp(16));scroll.addView(rows);setContentView(scroll);
        addText(getString(R.string.dictionary_backup_intro));
        status=addText("");
        if(!DictionaryBackupRuntime.supported()){status.setText(R.string.dictionary_backup_unsupported);return;}
        connection=addText(getString(R.string.dictionary_backup_not_connected));
        connect=button(R.string.dictionary_backup_connect,this::connect);
        code=addText("");
        recovery=field(R.string.dictionary_backup_recovery,true);
        recoveryConfirm=field(R.string.dictionary_backup_recovery_confirm,true);
        create=button(R.string.dictionary_backup_create,()->setup(false));
        restore=button(R.string.dictionary_backup_restore,()->new AlertDialog.Builder(this)
            .setMessage(R.string.dictionary_backup_restore_confirm).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->setup(true)).show());
        sync=button(R.string.dictionary_backup_sync,()->runTask(()->DictionaryBackupRuntime.sync(this,true,()->stopped)));
        daily=new CheckBox(this);daily.setText(R.string.dictionary_backup_daily);rows.addView(daily);
        daily.setOnCheckedChangeListener((v,value)->{
            if(updatingDaily||busy)return;
            setBusy(true);
            worker.execute(()->{
                boolean ok=DictionaryBackupRuntime.setDaily(this,value);
                main.post(()->{if(stopped)return;setBusy(false);if(!ok)status.setText(R.string.dictionary_backup_failed);refreshStatus();});
            });
        });
        last=addText("");
        disconnect=button(R.string.dictionary_backup_disconnect,()->new AlertDialog.Builder(this)
                .setMessage(R.string.dictionary_backup_disconnect_confirm).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(d,w)->disconnect()).show());
        disconnect.setEnabled(false);
        refreshStatus();
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private TextView addText(String value){TextView v=new TextView(this);v.setText(value);v.setTextSize(16);v.setPadding(0,dp(6),0,dp(6));rows.addView(v);return v;}
    private EditText field(int hint,boolean secret){
        EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|
            (secret?InputType.TYPE_TEXT_VARIATION_PASSWORD:InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);e.setSaveEnabled(false);
        e.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        rows.addView(e);return e;
    }
    private Button button(int label,Runnable action){Button b=new Button(this);b.setText(label);b.setOnClickListener(v->action.run());rows.addView(b);return b;}
    private void setBusy(boolean value){
        busy=value;
        for(Button b:new Button[]{connect,create,restore,sync,disconnect})if(b!=null)b.setEnabled(!value);
        if(daily!=null)daily.setEnabled(!value);
    }
    private void refreshStatus(){
        worker.execute(()->{
            boolean authorized=DictionaryBackupRuntime.hasOAuth(this);
            boolean enabled=DictionaryBackupRuntime.autoEnabled(this);
            long timestamp=DictionaryBackupRuntime.lastSuccessful(this);
            main.post(()->{
                if(stopped)return;
                updatingDaily=true;daily.setChecked(enabled);updatingDaily=false;
                last.setText(getString(R.string.dictionary_backup_last,timestamp==0?
                    getString(R.string.dictionary_backup_never):DateFormat.getDateTimeInstance().format(new Date(timestamp))));
                connection.setText(authorized?R.string.dictionary_backup_connection_local:R.string.dictionary_backup_not_connected);
                if(!busy){connect.setEnabled(!authorized);create.setEnabled(authorized);restore.setEnabled(authorized);sync.setEnabled(authorized);daily.setEnabled(authorized);disconnect.setEnabled(authorized);}
            });
        });
    }
    private void disconnect(){
        if(busy)return;
        setBusy(true);status.setText(R.string.dictionary_backup_wait);
        worker.execute(()->{
            boolean ok=DictionaryBackupRuntime.disconnect(this);
            main.post(()->{
                if(stopped)return;
                status.setText(ok?R.string.dictionary_backup_disconnected:R.string.dictionary_backup_failed);
                setBusy(false);refreshStatus();
            });
        });
    }
    private void connect(){
        if(busy)return;
        // Existing authorized records continue using their original client and token.
        // Never replace an existing connection on a normal Connect click.
        final DriveAppClient configured=DriveAppClient.configured();
        if(configured==null){status.setText(R.string.dictionary_backup_client_required);return;}
        beginAuthorization(configured.id,configured.secret);
    }
    private void beginAuthorization(String id,String secret){
        setBusy(true);status.setText(R.string.dictionary_backup_wait);
        worker.execute(()->{
            try{
                if(DictionaryBackupRuntime.hasOAuth(this)){main.post(()->finishAuth(false));return;}
                GoogleDeviceAuthorization auth=new GoogleDeviceAuthorization(id,secret);
                GoogleDeviceAuthorization.Session s=auth.begin(SystemClock.elapsedRealtime());
                main.post(()->{
                    if(stopped){s.cancel();return;}
                    authorization=auth;session=s;
                    code.setText(getString(R.string.dictionary_backup_code,s.verificationUrl,s.userCode));
                    schedulePoll(id,secret);
                });
            }catch(GoogleDeviceAuthorization.AuthorizationFailure error){
                main.post(()->finishAuthFailure(error.failure,error.httpStatus,"device_begin"));
            }catch(Exception e){main.post(()->finishAuthFailure(GoogleDeviceAuthorization.Failure.OTHER,0,"device_begin"));}
        });
    }
    private void schedulePoll(String id,String secret){
        final GoogleDeviceAuthorization.Session active=session;
        if(stopped||active==null)return;
        main.postDelayed(()->{
            if(stopped||session!=active)return;
            worker.execute(()->{
                GoogleDeviceAuthorization.Poll result=authorization.poll(active,SystemClock.elapsedRealtime());
                if(result.status==GoogleDeviceAuthorization.Status.AUTHORIZED){
                    boolean ok=!stopped&&DictionaryBackupRuntime.saveAuthorization(this,id,secret,result.refreshToken);
                    main.post(()->{
                        if(ok)finishAuth(true);
                        else finishAuthFailure(GoogleDeviceAuthorization.Failure.OTHER,0,"local_authorization_store");
                    });
                }else if(result.status==GoogleDeviceAuthorization.Status.WAIT||result.status==GoogleDeviceAuthorization.Status.PENDING||
                    result.status==GoogleDeviceAuthorization.Status.SLOW_DOWN){
                    main.post(()->schedulePoll(id,secret));
                }else main.post(()->finishAuthFailure(result.failure,result.httpStatus,"token_poll"));
            });
        },Math.max(1,active.nextPollMillis()-SystemClock.elapsedRealtime()));
    }
    private void finishAuthFailure(GoogleDeviceAuthorization.Failure reason,int statusCode,String stage){
        if(stopped)return;
        // Stage names are fixed call-site literals; reason is a closed enum; never log request or response.
        android.util.Log.i("MLeanDrive", "stage="+stage+" http="+statusCode+" reason="+reason.name());
        finishAuth(false);
        switch(reason){
            case INVALID_SCOPE:status.setText(R.string.dictionary_backup_invalid_scope);break;
            case INVALID_CLIENT:status.setText(R.string.dictionary_backup_invalid_client);break;
            case DENIED:status.setText(R.string.dictionary_backup_auth_denied);break;
            case EXPIRED:status.setText(R.string.dictionary_backup_auth_expired);break;
            case QUOTA:status.setText(R.string.dictionary_backup_auth_quota);break;
            case NETWORK:status.setText(R.string.dictionary_backup_auth_network);break;
            case INVALID_RESPONSE:status.setText(R.string.dictionary_backup_auth_response);break;
            default:break;
        }
    }
    private void finishAuth(boolean ok){
        if(stopped)return;
        session=null;authorization=null;code.setText("");setBusy(false);
        status.setText(ok?R.string.dictionary_backup_connected:R.string.dictionary_backup_failed);
        refreshStatus();
    }
    private void setup(boolean restoring){
        if(busy)return;
        char[] pass=new char[recovery.getText().length()];
        recovery.getText().getChars(0,pass.length,pass,0);recovery.setText("");
        if(pass.length<12){Arrays.fill(pass,'\0');status.setText(R.string.dictionary_backup_passphrase_short);return;}
        if(!restoring){
            char[] repeated=new char[recoveryConfirm.getText().length()];
            recoveryConfirm.getText().getChars(0,repeated.length,repeated,0);
            recoveryConfirm.setText("");
            boolean matches=Arrays.equals(pass,repeated);Arrays.fill(repeated,'\0');
            if(!matches){Arrays.fill(pass,'\0');status.setText(R.string.dictionary_backup_passphrase_mismatch);return;}
        }else recoveryConfirm.setText("");
        runTask(()->{
            try{
                if(restoring)return DictionaryBackupRuntime.restore(this,pass,true,()->stopped);
                DictionaryBackupCoordinator.Outcome initialized=DictionaryBackupRuntime.initialize(this,pass,()->stopped);
                return initialized==DictionaryBackupCoordinator.Outcome.UNCHANGED?
                    DictionaryBackupRuntime.sync(this,true,()->stopped):initialized;
            }finally{Arrays.fill(pass,'\0');}
        });
    }
    private interface Operation{DictionaryBackupCoordinator.Outcome run();}
    private void runTask(Operation operation){
        if(busy)return;
        setBusy(true);status.setText(R.string.dictionary_backup_wait);
        worker.execute(()->{
            DictionaryBackupCoordinator.Outcome outcome=operation.run();
            main.post(()->{
                if(stopped)return;
                setBusy(false);
                switch(outcome){
                    case BACKED_UP:status.setText(R.string.dictionary_backup_saved);break;
                    case RESTORED:status.setText(R.string.dictionary_backup_restored);break;
                    case UNCHANGED:status.setText(R.string.dictionary_backup_unchanged);break;
                    case RESTORE_REQUIRED:status.setText(R.string.dictionary_backup_restore_required);break;
                    default:status.setText(R.string.dictionary_backup_failed);
                }
                refreshStatus();
            });
        });
    }
    @Override protected void onDestroy(){
        stopped=true;if(session!=null)session.cancel();session=null;authorization=null;
        main.removeCallbacksAndMessages(null);worker.shutdownNow();
        super.onDestroy();
    }
}
