package com.liskovsoft.leankeyboard.ime;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;
import com.liskovsoft.leankeykeyboard.R;

/** One compact status strip; QR view appears only for one-time pairing. */
final class RelayPanel extends LinearLayout {
    private final LeanbackImeService service;
    private final Runnable close;
    private final RelayIdentity identity;
    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (disposed) return;
            onState(service.relayState());
            handler.postDelayed(this, 500);
        }
    };
    private final TextView state, hint;
    private final ImageView qr;
    private boolean showQr,disposed,failed;
    RelayPanel(LeanbackImeService service,Runnable close){
        super(service);this.service=service;this.close=close;identity=RelayIdentity.get(service);
        setOrientation(VERTICAL);setGravity(Gravity.CENTER);setBackgroundColor(0xff172129);
        LinearLayout bar=new LinearLayout(service);bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14),0,dp(14),0);
        state=new TextView(service);state.setTextColor(Color.WHITE);state.setTextSize(14);
        state.setSingleLine(true);
        bar.addView(state,new LinearLayout.LayoutParams(0,dp(36),1));
        state.setGravity(Gravity.CENTER_VERTICAL);
        hint=new TextView(service);hint.setTextColor(0xffb4c8d2);hint.setTextSize(12);
        hint.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(hint,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,dp(36)));
        addView(bar,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,dp(36)));
        qr=new ImageView(service);qr.setScaleType(ImageView.ScaleType.FIT_CENTER);qr.setBackgroundColor(Color.WHITE);
        qr.setContentDescription(service.getString(R.string.relay_qr_description));
        addView(qr,new LinearLayout.LayoutParams(dp(190),dp(190)));
        
        state.setText(R.string.relay_connecting);
        setQrVisible(!identity.isPaired());
    }
    void start(){service.ensureRelay(true);handler.post(refresh);}
    int height(){return dp(showQr?238:36);}
    private void setQrVisible(boolean value){
        showQr=value;qr.setVisibility(value?VISIBLE:GONE);
        hint.setText(value?R.string.relay_pair_hint:R.string.relay_control_hint);
        if(value && qr.getDrawable()==null){
            try{
                BitMatrix matrix=new QRCodeWriter().encode(identity.pairingUrl(),BarcodeFormat.QR_CODE,480,480);
                int w=matrix.getWidth(),h=matrix.getHeight();int[] pixels=new int[w*h];
                for(int y=0;y<h;y++)for(int x=0;x<w;x++)pixels[y*w+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
                Bitmap bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);bitmap.setPixels(pixels,0,w,0,0,w,h);qr.setImageBitmap(bitmap);
            }catch(Exception ignored){state.setText(R.string.relay_error);}
        }
        ViewGroup.LayoutParams params=getLayoutParams();
        if(params!=null){params.height=height();setLayoutParams(params);}
    }
    private void onState(String value){
        if(disposed)return;
        failed = false;
        switch(value){
            case "idle":
            case "connecting":state.setText(R.string.relay_connecting);break;
            case "ready":state.setText(showQr?R.string.relay_scan:R.string.relay_ready);break;
            case "inserted":state.setText(R.string.relay_inserted);break;
            case "rejected":state.setText(R.string.relay_rejected);break;
            case "network":state.setText(R.string.relay_network);break;
            case "uncertain":failed=true;state.setText(R.string.relay_uncertain);break;
            case "expired":failed=true;state.setText(R.string.relay_expired);break;
            default:failed=true;state.setText(R.string.relay_error);
        }
    }
    boolean onRemoteKeyUp(int code){
        if(code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_ESCAPE){close.run();return true;}
        if(code==KeyEvent.KEYCODE_DPAD_CENTER||code==KeyEvent.KEYCODE_ENTER||code==KeyEvent.KEYCODE_NUMPAD_ENTER){
            if(failed){close.run();return true;}
            if(showQr){identity.paired();setQrVisible(false);state.setText(R.string.relay_ready);}else{setQrVisible(true);state.setText(R.string.relay_scan);}
        }
        return true;
    }
    void dispose(){disposed=true;handler.removeCallbacks(refresh);qr.setImageDrawable(null);}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
