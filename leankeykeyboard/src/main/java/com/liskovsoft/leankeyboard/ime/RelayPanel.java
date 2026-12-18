package com.liskovsoft.leankeyboard.ime;
import android.graphics.Color;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.os.Handler;
import android.os.Looper;
import com.liskovsoft.leankeykeyboard.R;

/** Regular reception indicator, independent of pairing and safe with TYPE_NULL editors. */
final class RelayPanel extends LinearLayout {
    private final LeanbackImeService service;
    private final Runnable close;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final TextView state;
    private boolean disposed;
    private final Runnable refresh=new Runnable(){
        @Override public void run(){
            if(disposed)return;
            state.setText(getResources().getString(R.string.relay_editor_label)+": "+label(service.relayState())+"   •   "+
                    getResources().getString(R.string.clipboard_title)+": "+label(ClipboardRelayService.status()));
            handler.postDelayed(this,500);
        }
    };
    RelayPanel(LeanbackImeService service,Runnable close){
        super(service);this.service=service;this.close=close;
        setOrientation(VERTICAL);setGravity(Gravity.CENTER);setBackgroundColor(0xff172129);
        state=new TextView(service);state.setTextColor(Color.WHITE);state.setTextSize(14);state.setGravity(Gravity.CENTER);
        state.setSingleLine(true);addView(state,new LayoutParams(-1,dp(36)));
    }
    private String label(String s){
        int resource;
        switch(s){
            case "ready":case "inserted":resource=R.string.relay_ready_short;break;
            case "connecting":case "network":resource=R.string.relay_connecting;break;
            case "uncertain":resource=R.string.relay_uncertain;break;
            case "error":case "expired":resource=R.string.relay_error;break;
            default:resource=R.string.relay_offline_short;break;
        }
        return service.getString(resource);
    }
    void start(){service.ensureRelay(false);ClipboardRelayService.ensureStarted(service,false);handler.post(refresh);}
    int height(){return dp(36);}
    boolean onRemoteKeyUp(int code){
        if(code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_ESCAPE||code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER||code==KeyEvent.KEYCODE_NUMPAD_ENTER)close.run();
        return true;
    }
    void dispose(){disposed=true;handler.removeCallbacks(refresh);}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
