package com.liskovsoft.leankeyboard.ime;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;
import com.liskovsoft.leankeykeyboard.R;

/** One-time pairing/relink only, accessed via settings. */
public final class RelayPairActivity extends Activity {
    private RelayIdentity identity;
    private TextView status;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable update=new Runnable(){
        @Override public void run(){
            String s=ClipboardRelayService.status();
            status.setText(("ready".equals(s)||"inserted".equals(s))?R.string.relay_scan:R.string.relay_connecting);
            main.postDelayed(this,750);
        }
    };
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        identity=RelayIdentity.get(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24),dp(12),dp(24),dp(12));
        TextView title=new TextView(this);title.setText(R.string.relay_pair_settings);title.setTextSize(24);root.addView(title);
        status=new TextView(this);status.setText(R.string.relay_connecting);status.setTextSize(16);root.addView(status);
        ImageView qr=new ImageView(this);qr.setContentDescription(getString(R.string.relay_qr_description));qr.setBackgroundColor(Color.WHITE);
        root.addView(qr,new LinearLayout.LayoutParams(dp(220),dp(220)));
        try{
            BitMatrix matrix=new QRCodeWriter().encode(identity.pairingUrl(),BarcodeFormat.QR_CODE,480,480);
            int w=matrix.getWidth(),h=matrix.getHeight();int[] pixels=new int[w*h];
            for(int y=0;y<h;y++)for(int x=0;x<w;x++)pixels[y*w+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
            qr.setImageBitmap(Bitmap.createBitmap(pixels,0,w,w,h,Bitmap.Config.ARGB_8888));
        }catch(Exception e){status.setText(R.string.relay_error);}
        Button done=new Button(this);done.setText(R.string.relay_pair_done);root.addView(done);
        done.setOnClickListener(v->{identity.paired();ClipboardRelayService.ensureStarted(this,false);finish();});
        setContentView(root);done.requestFocus();
        ClipboardRelayService.setEnabled(this,true);
        ClipboardRelayService.ensureStarted(this,true);
        main.post(update);
    }
    @Override public void onDestroy(){
        main.removeCallbacks(update);
        if(identity!=null&&!identity.isPaired())stopService(new android.content.Intent(this,ClipboardRelayService.class));
        super.onDestroy();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
}
