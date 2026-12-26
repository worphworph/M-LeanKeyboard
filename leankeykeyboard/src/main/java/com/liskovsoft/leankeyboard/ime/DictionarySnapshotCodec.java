package com.liskovsoft.leankeyboard.ime;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Canonical local dictionary payload; the existing encrypted backup envelope is unchanged. */
final class DictionarySnapshotCodec {
    static String row(LocalWordLearning.Entry e){
        return e.kind+"|"+e.word+"|"+e.count+"|"+e.time;
    }
    static String metadata(LocalWordLearning.Entry e){return e.contexts+"|"+e.count+"|"+e.time;}
    static String metadataKey(String key){return "context:"+key;}
    static LocalWordLearning.Entry parseLocal(String row,String metadata){
        LocalWordLearning.Entry e=parseRow(row,1);
        if(e==null)return null;
        if(metadata==null)return e;
        try{
            String[] f=metadata.split("\\|",-1);
            if(f.length!=3)return e;
            int mask=Integer.parseInt(f[0]);
            if(!DictionaryWordContext.valid(e.kind,mask)||Integer.parseInt(f[1])!=e.count||Long.parseLong(f[2])!=e.time)return e;
            return new LocalWordLearning.Entry(e.kind,e.word,e.count,e.time,mask);
        }catch(RuntimeException ex){return e;}
    }
    static byte[] encode(List<LocalWordLearning.Entry> entries){
        int version=1;
        for(LocalWordLearning.Entry e:entries)if(e.contexts!=0){
            version=Math.max(version,e.kind==LocalWordLearning.WORD?2:3);
        }
        List<String> rows=new ArrayList<>();
        for(LocalWordLearning.Entry e:entries)rows.add(row(e)+(version>=2?"|"+e.contexts:""));
        Collections.sort(rows);
        return (("MLD"+version+"\n")+join(rows)).getBytes(StandardCharsets.UTF_8);
    }
    private static String join(List<String> rows){
        StringBuilder out=new StringBuilder();
        for(String row:rows){if(out.length()>0)out.append('\n');out.append(row);}
        return out.toString();
    }
    static Map<String,LocalWordLearning.Entry> decode(byte[] bytes){
        if(bytes==null||bytes.length>256*1024)return null;
        String decoded=new String(bytes,StandardCharsets.UTF_8);
        int version=decoded.startsWith("MLD3\n")?3:decoded.startsWith("MLD2\n")?2:decoded.startsWith("MLD1\n")?1:0;
        if(version==0||!Arrays.equals(bytes,decoded.getBytes(StandardCharsets.UTF_8)))return null;
        Map<String,LocalWordLearning.Entry> entries=new HashMap<>();
        if(decoded.length()>5)for(String row:decoded.substring(5).split("\n",-1)){
            LocalWordLearning.Entry e=parseRow(row,version);
            if(e==null||entries.put(LocalWordLearning.key(e),e)!=null||entries.size()>LocalWordLearning.MAX_WORDS)return null;
        }
        return entries;
    }
    private static LocalWordLearning.Entry parseRow(String row,int version){
        try{
            String[] f=row.split("\\|",-1);
            if(f.length!=(version>=2?5:4))return null;
            int kind=Integer.parseInt(f[0]);int count=Integer.parseInt(f[2]);long time=Long.parseLong(f[3]);
            int contexts=version>=2?Integer.parseInt(f[4]):0;
            if(version<3&&((kind!=LocalWordLearning.WORD&&contexts!=0)||(contexts&~DictionaryWordContext.LEGACY_TEXT)!=0))return null;
            if(kind<0||kind>2||!f[1].equals(LocalWordLearning.normalized(f[1],kind))||
                count<1||count>1000000||time<0||!DictionaryWordContext.valid(kind,contexts))return null;
            return new LocalWordLearning.Entry(kind,f[1],count,time,contexts);
        }catch(RuntimeException ex){return null;}
    }
}
