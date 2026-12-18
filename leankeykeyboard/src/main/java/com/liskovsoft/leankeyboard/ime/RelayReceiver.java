package com.liskovsoft.leankeyboard.ime;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Runs only while a compatible editor is deliberately armed. No microphone. */
final class RelayReceiver {
    interface Listener { void state(String state); }
    private static final String BASE="https://m-keyboard-relay.mariusz-pucek.workers.dev/v1/";
    // Serialize old close and new open across focus changes.
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"KeyboardRelay");t.setDaemon(true);return t;});
    private static final int MAX_RESPONSE=400000;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final LeanbackImeService service;
    private final long generation;
    private final RelayIdentity identity;
    private final Listener listener;
    private final String session=RelayIdentity.random(16);
    private final AtomicBoolean closed=new AtomicBoolean();
    private final Map<String,String> attempted=new HashMap<>();
    RelayReceiver(LeanbackImeService service,RelayIdentity identity,Listener listener){
        this.service=service;this.identity=identity;this.listener=listener;generation=service.editorGeneration();
    }
    void start(){IO.execute(this::run);}
    void close(){closed.set(true);}
    private void notifyState(String state){main.post(()->{if(!closed.get())listener.state(state);});}
    private JSONObject body()throws Exception{return new JSONObject().put("session",session);}
    private void run(){
        boolean open=false;
        try{
            if(closed.get())return;
            for(int i=0;i<3&&!closed.get();i++){
                try {
                    Response result=call("open",body().put("controllerHash",identity.controllerHash));
                    if(result.code==200){open=true;break;}
                    if(result.code!=404&&result.code!=503&&result.code!=502)break;
                }catch(Exception ignored){}
                SystemClock.sleep(700);
            }
            if(!open){notifyState("error");return;}
            notifyState("ready");
            long lastSuccess=SystemClock.elapsedRealtime();
            while(!closed.get()){
                try{
                    Response r=call("poll",body());
                    if(r.code==409){notifyState("expired");return;}
                    if(r.code!=200)throw new IllegalStateException("relay_http");
                    lastSuccess=SystemClock.elapsedRealtime();
                    JSONObject message=r.data.optJSONObject("message");
                    if(message!=null){
                        String id=message.optString("id"),text=message.optString("text");
                        if(!id.matches("[A-Za-z0-9_-]{16,80}")||text.isEmpty()||text.getBytes(StandardCharsets.UTF_8).length>65536){notifyState("error");return;}
                        // Record every attempt, even one with ambiguous outcome. Never reinsert.
                        String result=attempted.get(id);
                        if(result==null){
                            result=commit(text);
                            attempted.put(id,result);
                            if("uncertain".equals(result)){notifyState("uncertain");return;}
                        }
                        if(closed.get())return;
                        Response ack=call("ack",body().put("messageId",id).put("result",result));
                        if(ack.code==200)notifyState(result);
                        else if(ack.code==409){notifyState("expired");return;}
                        else throw new IllegalStateException("ack_http");
                    } else if(attempted.isEmpty())notifyState("ready");
                }catch(Exception ignored){
                    if(SystemClock.elapsedRealtime()-lastSuccess>14000){notifyState("error");return;}
                    notifyState("network");
                }
                if(!closed.get())SystemClock.sleep(2200);
            }
        }catch(Exception ignored){notifyState("error");}
        finally{
            if(open){try{call("close",body());}catch(Exception ignored){}}
        }
    }
    private String commit(String text){
        CountDownLatch done=new CountDownLatch(1);
        AtomicBoolean result=new AtomicBoolean();
        AtomicInteger phase=new AtomicInteger(0);
        main.post(()->{
            try{
                if(phase.compareAndSet(0,1)&&!closed.get()&&generation==service.editorGeneration()&&service.isInputViewShown()&&service.canDictate()){
                    result.set(service.insertDictationText(generation,text));
                }
            }finally{done.countDown();}
        });
        try{
            if(!done.await(3,TimeUnit.SECONDS))return phase.compareAndSet(0,2)?"rejected":"uncertain";
            return result.get()?"inserted":"rejected";
        }catch(InterruptedException e){Thread.currentThread().interrupt();return phase.compareAndSet(0,2)?"rejected":"uncertain";}
    }
    private Response call(String action,JSONObject data)throws Exception{
        HttpsURLConnection connection=(HttpsURLConnection)new URL(BASE+identity.deviceId+"/"+action).openConnection();
        connection.setConnectTimeout(3500);connection.setReadTimeout(4000);connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);connection.setRequestMethod("POST");connection.setDoOutput(true);
        connection.setRequestProperty("Authorization","Bearer "+identity.deviceSecret);
        connection.setRequestProperty("Content-Type","application/json");
        byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);
        connection.setFixedLengthStreamingMode(bytes.length);
        try{
            try(OutputStream out=connection.getOutputStream()){out.write(bytes);}
            int code=connection.getResponseCode();
            InputStream stream=code<400?connection.getInputStream():connection.getErrorStream();
            if(stream==null)return new Response(code,new JSONObject());
            try(InputStream in=stream;ByteArrayOutputStream buffer=new ByteArrayOutputStream()){
                byte[] part=new byte[4096];int n,total=0;
                while((n=in.read(part))!=-1){total+=n;if(total>MAX_RESPONSE)throw new IllegalStateException("response_too_large");buffer.write(part,0,n);}
                JSONObject json;
                try{json=new JSONObject(buffer.toString("UTF-8"));}catch(Exception ignored){json=new JSONObject();}
                return new Response(code,json);
            }
        }finally{connection.disconnect();}
    }
    private static final class Response{
        final int code;final JSONObject data;
        Response(int code,JSONObject data){this.code=code;this.data=data;}
    }
}
