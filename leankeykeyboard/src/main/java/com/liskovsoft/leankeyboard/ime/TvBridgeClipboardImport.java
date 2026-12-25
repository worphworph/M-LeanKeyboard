package com.liskovsoft.leankeyboard.ime;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.PersistableBundle;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** User-enabled system clipboard history, via an existing IME/service event or explicit
 * opening of history. Only ordinary non-sensitive plain text, never a timer or polling. */
final class TvBridgeClipboardImport {
    private static String lastTagged,lastOrdinary;
    private static boolean plainNonSensitive(ClipDescription desc){
        if(desc==null||!desc.hasMimeType("text/plain"))return false;
        PersistableBundle extras=desc.getExtras();
        return extras==null||!extras.getBoolean(TvBridgeClipboardTag.SENSITIVE,false);
    }
    private static boolean taggedHint(ClipDescription desc){
        PersistableBundle extras=desc==null?null:desc.getExtras();
        return extras!=null&&(extras.containsKey(TvBridgeClipboardTag.SELECTED)||extras.containsKey(TvBridgeClipboardTag.ID));
    }
    private static String id(ClipDescription desc){
        if(!plainNonSensitive(desc))return null;
        PersistableBundle extras=desc.getExtras();
        if(extras==null)return null;
        return TvBridgeClipboardTag.eligibleId(true,desc.getLabel(),true,
                extras.getBoolean(TvBridgeClipboardTag.SELECTED,false),false,
                extras.getString(TvBridgeClipboardTag.ID),null);
    }
    private static long timestamp(ClipDescription desc){
        return Build.VERSION.SDK_INT>=26?desc.getTimestamp():0;
    }
    static void onHistoryOpen(LeanbackImeService service){
        if(!service.isClipboardHistoryAllowed())return;
        importCurrent(service);
    }
    // Caller verifies the current default IME and active editor privacy first.
    static void onClipboardChanged(Context context){importCurrent(context);}
    private static AtomicFile marker(Context context,boolean tagged){
        return new AtomicFile(new File(context.getNoBackupFilesDir(),tagged
                ?"tvbridge-last-clipboard-id":"system-last-clipboard-fingerprint"));
    }
    private static boolean alreadyImported(Context context,boolean tagged,String key){
        if(key.equals(tagged?lastTagged:lastOrdinary))return true;
        try{
            if(key.equals(new String(marker(context,tagged).readFully(),StandardCharsets.US_ASCII))){
                if(tagged)lastTagged=key;else lastOrdinary=key;
                return true;
            }
        }catch(Exception ignored){}
        return false;
    }
    private static void mark(Context context,boolean tagged,String key){
        if(tagged)lastTagged=key;else lastOrdinary=key;
        AtomicFile file=marker(context,tagged);
        FileOutputStream stream=null;
        try{
            stream=file.startWrite();stream.write(key.getBytes(StandardCharsets.US_ASCII));file.finishWrite(stream);
        }catch(Exception ignored){if(stream!=null)file.failWrite(stream);}
    }
    private static String boundedPlainText(ClipData clip){
        if(clip==null||clip.getItemCount()!=1||!plainNonSensitive(clip.getDescription()))return null;
        ClipData.Item item=clip.getItemAt(0);
        if(item.getUri()!=null||item.getIntent()!=null)return null;
        CharSequence text=item.getText(); // never coerce URI, HTML or Intent
        return text==null||text.length()==0||text.length()>ClipboardHistory.MAX_TEXT_LENGTH?null:text.toString();
    }
    private static synchronized void importCurrent(Context context){
        if(Build.VERSION.SDK_INT<24)return; // no reliable sensitive metadata on older platforms
        try{
            ClipboardManager manager=(ClipboardManager)context.getSystemService(Context.CLIPBOARD_SERVICE);
            if(manager==null)return;
            ClipDescription before=manager.getPrimaryClipDescription();
            if(!plainNonSensitive(before))return;
            String taggedId=id(before);
            boolean tagged=taggedId!=null;
            // Malformed tagged copies are not ordinary fallback. Untagged ordinary
            // plain text is allowed by the user's system-history preference.
            if(!tagged&&taggedHint(before))return;
            if(tagged&&alreadyImported(context,true,taggedId))return;
            ClipData clip=manager.getPrimaryClip();
            if(clip==null)return;
            ClipDescription after=clip.getDescription();
            if(!plainNonSensitive(after)||timestamp(before)!=timestamp(after))return;
            if(tagged? !taggedId.equals(id(after)):taggedHint(after))return;
            String text=boundedPlainText(clip);
            if(text==null)return;
            String key=tagged?taggedId:SystemClipboardFingerprint.of(timestamp(after),text);
            if(key==null||alreadyImported(context,tagged,key))return;
            if(!ClipboardHistory.get(context).record(text))return;
            mark(context,tagged,key);
        }catch(RuntimeException ignored){}
    }
    // Only supplied, already confirmed and remembered content; does not read the clipboard.
    static synchronized void markOrdinaryAlreadyRemembered(Context context,ClipData saved){
        if(Build.VERSION.SDK_INT<24)return;
        try{
            if(saved==null||taggedHint(saved.getDescription()))return;
            String text=boundedPlainText(saved);
            if(text==null)return;
            String key=SystemClipboardFingerprint.of(timestamp(saved.getDescription()),text);
            if(key!=null&&!alreadyImported(context,false,key))mark(context,false,key);
        }catch(RuntimeException ignored){}
    }
}
