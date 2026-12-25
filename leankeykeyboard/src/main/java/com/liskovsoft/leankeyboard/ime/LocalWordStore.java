package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Locale;
import java.util.Map;

/** Private app-only data; manifest disables Android backup. No network synchronization. */
public final class LocalWordStore {
    private static LocalWordStore instance;
    private final SharedPreferences prefs;
    final LocalWordLearning dictionary = new LocalWordLearning();
    private LocalWordStore(Context c) {
        prefs=c.getApplicationContext().getSharedPreferences("mlean_local_words_v1",Context.MODE_PRIVATE);
        for(Map.Entry<String,?> row:prefs.getAll().entrySet()) try {
            if(!(row.getValue() instanceof String)) continue;
            String[] fields=((String)row.getValue()).split("\\|",4);
            if(fields.length==4) {
                LocalWordLearning.Entry e = new LocalWordLearning.Entry(Integer.parseInt(fields[0]),fields[1],Integer.parseInt(fields[2]),Long.parseLong(fields[3]));
                if(row.getKey().equals(LocalWordLearning.key(e))) dictionary.load(e);
            }
        } catch(RuntimeException ignored) {}
    }
    public static synchronized LocalWordStore get(Context c) {
        if(instance==null) instance=new LocalWordStore(c);
        return instance;
    }
    synchronized void record(String word) {
        if(word==null) return;
        LocalWordLearning.Entry e = dictionary.record(word,System.currentTimeMillis());
        if(e==null) return;
        SharedPreferences.Editor write=prefs.edit().putString(LocalWordLearning.key(e),encode(e));
        String evicted=dictionary.evict();
        if(evicted!=null) write.remove(evicted);
        write.apply();
    }
    private static String encode(LocalWordLearning.Entry e) { return e.kind+"|"+e.word+"|"+e.count+"|"+e.time; }
    public synchronized byte[] snapshot() {
        java.util.List<String> rows=new java.util.ArrayList<>();
        for(LocalWordLearning.Entry e:dictionary.snapshot()) rows.add(encode(e));
        java.util.Collections.sort(rows);
        StringBuilder out=new StringBuilder("MLD1\n");
        for(int i=0;i<rows.size();i++) { if(i>0) out.append('\n'); out.append(rows.get(i)); }
        return out.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    public synchronized boolean restore(byte[] candidate,byte[] expectedCurrent) {
        if(candidate==null || candidate.length>256*1024 || !java.util.Arrays.equals(snapshot(),expectedCurrent)) return false;
        String decoded=new String(candidate,java.nio.charset.StandardCharsets.UTF_8);
        if(!decoded.startsWith("MLD1\n") || !java.util.Arrays.equals(candidate,decoded.getBytes(java.nio.charset.StandardCharsets.UTF_8)))return false;
        java.util.Map<String,LocalWordLearning.Entry> rows=new java.util.HashMap<>();
        if(decoded.length()>5) for(String row:decoded.substring(5).split("\n",-1)) try {
            String[] f=row.split("\\|",-1); if(f.length!=4)return false;
            LocalWordLearning.Entry e=new LocalWordLearning.Entry(Integer.parseInt(f[0]),f[1],Integer.parseInt(f[2]),Long.parseLong(f[3]));
            if(e.kind<0 || e.kind>2 || !e.word.equals(LocalWordLearning.normalized(e.word,e.kind)) || e.count<1 || e.count>1000000 || e.time<0 || rows.put(LocalWordLearning.key(e),e)!=null || rows.size()>LocalWordLearning.MAX_WORDS)return false;
        } catch(RuntimeException ex){return false;}
        SharedPreferences.Editor write=prefs.edit().clear();
        for(LocalWordLearning.Entry e:rows.values())write.putString(LocalWordLearning.key(e),encode(e));
        if(!write.commit())return false;
        dictionary.clear();
        for(LocalWordLearning.Entry e:rows.values())dictionary.load(e);
        return true;
    }
    /** Private UI snapshot; the exact immutable entry is retained only while that screen is open. */
    public static final class StoredEntry {
        public final String word;
        private final LocalWordLearning.Entry exact;
        private StoredEntry(LocalWordLearning.Entry exact){this.exact=exact;this.word=exact.word;}
    }
    public synchronized java.util.List<StoredEntry> search(String query) {
        if(query==null || query.length()>96)return java.util.Collections.emptyList();
        String needle=query.trim().toLowerCase(Locale.ROOT);
        java.util.List<LocalWordLearning.Entry> entries=new java.util.ArrayList<>();
        for(LocalWordLearning.Entry e:dictionary.snapshot())
            if(e.word.toLowerCase(Locale.ROOT).contains(needle))entries.add(e);
        java.util.Collections.sort(entries,(a,b)->{
            int compared=a.word.toLowerCase(Locale.ROOT).compareTo(b.word.toLowerCase(Locale.ROOT));
            return compared!=0?compared:Integer.compare(a.kind,b.kind);
        });
        java.util.List<StoredEntry> result=new java.util.ArrayList<>(entries.size());
        for(LocalWordLearning.Entry e:entries)result.add(new StoredEntry(e));
        return result;
    }
    public synchronized boolean remove(StoredEntry expected) {
        if(expected==null)return false;
        synchronized(dictionary){
            LocalWordLearning.Entry exact=expected.exact;
            if(!dictionary.snapshot().contains(exact))return false;
            if(!prefs.edit().remove(LocalWordLearning.key(exact)).commit())return false;
            return dictionary.removeExact(exact);
        }
    }
    public synchronized boolean clear() {
        if(!prefs.edit().clear().commit())return false;
        dictionary.clear();
        return true;
    }
}
