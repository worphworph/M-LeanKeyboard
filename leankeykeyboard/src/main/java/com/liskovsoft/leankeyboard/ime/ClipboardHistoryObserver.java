package com.liskovsoft.leankeyboard.ime;

import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;

/** A single process-local event listener shared by the existing IME and receiver lifecycles.
 * This class never starts services and does not read the clipboard until a real change event. */
final class ClipboardHistoryObserver {
    private static LeanbackImeService ime;
    private static ClipboardRelayService receiver;
    private static ClipboardManager manager;
    private static Context app;
    private static final ClipboardManager.OnPrimaryClipChangedListener change=ClipboardHistoryObserver::changed;

    static synchronized void attachIme(LeanbackImeService service){ime=service;register(service);}
    static synchronized void detachIme(LeanbackImeService service){if(ime==service)ime=null;releaseIfUnused();}
    static synchronized void attachReceiver(ClipboardRelayService service){receiver=service;register(service);}
    static synchronized void detachReceiver(ClipboardRelayService service){if(receiver==service)receiver=null;releaseIfUnused();}
    private static void register(Context context){
        if(manager!=null||Build.VERSION.SDK_INT<24)return;
        try{
            Context application=context.getApplicationContext();
            ClipboardManager clipboard=(ClipboardManager)application.getSystemService(Context.CLIPBOARD_SERVICE);
            if(clipboard==null)return;
            clipboard.addPrimaryClipChangedListener(change);
            manager=clipboard;app=application;
        }catch(RuntimeException ignored){}
    }
    private static void releaseIfUnused(){
        if(ClipboardObserverPolicy.hasOwner(ime!=null,receiver!=null))return;
        if(manager!=null){
            try{manager.removePrimaryClipChangedListener(change);}
            catch(RuntimeException ignored){}
        }
        manager=null;app=null;
    }
    private static synchronized void changed(){
        if(app==null)return;
        try{
            String id=Settings.Secure.getString(app.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
            boolean activeDefault=id!=null&&id.startsWith(app.getPackageName()+"/");
            boolean live=ClipboardObserverPolicy.hasOwner(ime!=null,receiver!=null&&receiver.clipboardObserverEligible());
            // No editor means ordinary app-level copy; an active secure/private editor
            // blocks recording, even if the remote receiver also owns the listener.
            boolean editorPresent=ime!=null&&ime.getCurrentInputConnection()!=null;
            boolean editorAllowed=!editorPresent||ime.isClipboardHistoryAllowed();
            if(ClipboardObserverPolicy.mayImport(activeDefault,live,editorPresent,editorAllowed))
                TvBridgeClipboardImport.onClipboardChanged(app);
        }catch(RuntimeException ignored){}
    }
}
