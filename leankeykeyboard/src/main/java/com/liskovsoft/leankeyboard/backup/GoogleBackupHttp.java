package com.liskovsoft.leankeyboard.backup;

import java.io.*;
import java.net.URL;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;

/** Fixed Google HTTPS endpoints only, bounded IO, no redirects, no logs or exception body. */
final class GoogleBackupHttp {
    interface Transport { Reply call(String method,String url,Map<String,String> headers,byte[] body,int max) throws Exception; }
    static final class Reply {
        final int code; final byte[] bytes;
        Reply(int code,byte[] bytes){this.code=code;this.bytes=bytes;}
    }
    static final Transport LIVE = (method,raw,headers,body,max)->{
        URL url=new URL(raw);
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||url.getRef()!=null||
            (url.getPort()!=-1&&url.getPort()!=443)||
            !("oauth2.googleapis.com".equals(url.getHost())||"www.googleapis.com".equals(url.getHost())))
            throw new IOException("invalid_google_endpoint");
        HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
        try {
            connection.setConnectTimeout(10000);connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);connection.setUseCaches(false);
            connection.setRequestMethod(method);
            for(Map.Entry<String,String> h:headers.entrySet())connection.setRequestProperty(h.getKey(),h.getValue());
            if(body!=null){
                connection.setDoOutput(true);connection.setFixedLengthStreamingMode(body.length);
                try(OutputStream out=connection.getOutputStream()){out.write(body);}
            }
            long deadline=System.nanoTime()+30_000_000_000L;
            int code=connection.getResponseCode();
            long declared=connection.getContentLength();
            if(declared>max)throw new IOException("response_too_large");
            InputStream stream=code>=200&&code<300?connection.getInputStream():connection.getErrorStream();
            if(stream==null)return new Reply(code,new byte[0]);
            try(InputStream in=stream;ByteArrayOutputStream result=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;
                while((n=in.read(buf))!=-1){
                    if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline||result.size()+n>max)throw new IOException("response_limit");
                    result.write(buf,0,n);
                }
                return new Reply(code,result.toByteArray());
            }
        }finally{connection.disconnect();}
    };
}
