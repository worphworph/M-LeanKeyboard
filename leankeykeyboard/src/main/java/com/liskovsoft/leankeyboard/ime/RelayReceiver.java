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

/** Independent authenticated editor/clipboard sessions. Only the target commits on main. */
final class RelayReceiver {
    interface Listener { void state(String state); }
    interface Target { Outcome apply(String messageId,String text); boolean available(); }
    static final class Outcome {
        final String state; final JSONObject detail;
        Outcome(String state, JSONObject detail){this.state=state;this.detail=detail;}
        static Outcome of(String state){return new Outcome(state,null);}
    }
    private static final String BASE="https://m-keyboard-relay.mariusz-pucek.workers.dev/v1/";
    // Serialize old close and new open across focus changes.
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"KeyboardRelay");t.setDaemon(true);return t;});
    private static final ExecutorService CLIP_IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"ClipboardRelay");t.setDaemon(true);return t;});
    private static final int MAX_RESPONSE=400000;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Target target;
    private final boolean clipboard;
    private final RelayIdentity identity;
    private final Listener listener;
    private final String session=RelayIdentity.random(16);
    private final AtomicBoolean closed=new AtomicBoolean();
    private final Map<String,Outcome> attempted=new HashMap<>();
    RelayReceiver(LeanbackImeService service,RelayIdentity identity,Listener listener){
        this(identity,false,new Target(){
            final long generation=service.editorGeneration();
            public boolean available(){return generation==service.editorGeneration()&&service.isInputViewShown()&&service.canDictate();}
            public Outcome apply(String messageId,String text){return Outcome.of(service.insertRemoteText(generation,text)?"inserted":"rejected");}
        },listener);
    }
    RelayReceiver(RelayIdentity identity,boolean clipboard,Target target,Listener listener) {
        this.identity=identity;this.clipboard=clipboard;this.target=target;this.listener=listener;
    }
    void start(){(clipboard?CLIP_IO:IO).execute(this::run);}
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
                        Outcome result=attempted.get(id);
                        if(result==null){
                            result=commit(id,text);
                            attempted.put(id,result);

                        }
                        if(closed.get())return;
                        JSONObject receipt=body().put("messageId",id).put("result",result.state);
                        if(result.detail!=null)receipt.put("detail",result.detail);
                        Response ack=call("ack",receipt);
                        if(ack.code==200){notifyState(result.state);if("uncertain".equals(result.state)&&!clipboard)return;}
                        else if(ack.code==409){notifyState("expired");return;}
                        else throw new IllegalStateException("ack_http");
                    } else notifyState("ready");
                }catch(Exception ignored){
                    if(SystemClock.elapsedRealtime()-lastSuccess>14000){notifyState("error");return;}
                    notifyState("network");
                }
                if(!closed.get())SystemClock.sleep(clipboard?7500:2200);
            }
        }catch(Exception ignored){notifyState("error");}
        finally{
            if(open){try{call("close",body());}catch(Exception ignored){}}
        }
    }
    private Outcome commit(String messageId,String text){
        CountDownLatch done=new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<Outcome> result=new java.util.concurrent.atomic.AtomicReference<>(Outcome.of("rejected"));
        AtomicInteger phase=new AtomicInteger(0);
        main.post(()->{
            try{
                if(phase.compareAndSet(0,1)&&!closed.get()&&target.available()){
                    result.set(target.apply(messageId,text));
                }
            }catch(RuntimeException e){result.set(Outcome.of("uncertain"));}
            finally{done.countDown();}
        });
        try{
            if(!done.await(3,TimeUnit.SECONDS))return Outcome.of(phase.compareAndSet(0,2)?"rejected":"uncertain");
            return result.get();
        }catch(InterruptedException e){Thread.currentThread().interrupt();return Outcome.of(phase.compareAndSet(0,2)?"rejected":"uncertain");}
    }
    private Response call(String action,JSONObject data)throws Exception{
        HttpsURLConnection connection=(HttpsURLConnection)new URL(BASE+identity.deviceId+"/"+(clipboard?"clipboard/":"")+action).openConnection();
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
