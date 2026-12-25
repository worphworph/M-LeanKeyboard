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
        Map<String,?> saved=prefs.getAll();
        for(Map.Entry<String,?> row:saved.entrySet()) {
            if(!(row.getValue() instanceof String)||row.getKey().startsWith("context:"))continue;
            Object metadata=saved.get(DictionarySnapshotCodec.metadataKey(row.getKey()));
            LocalWordLearning.Entry e=DictionarySnapshotCodec.parseLocal((String)row.getValue(),metadata instanceof String?(String)metadata:null);
            if(e!=null&&row.getKey().equals(LocalWordLearning.key(e)))dictionary.load(e);
        }
    }
    public static synchronized LocalWordStore get(Context c) {
        if(instance==null) instance=new LocalWordStore(c);
        return instance;
    }
    synchronized boolean record(int category,int context,String word) {
        if(word==null)return false;
        LocalWordLearning.Entry e=dictionary.record(category,word,System.currentTimeMillis(),context);
        if(e==null)return false;
        SharedPreferences.Editor write=prefs.edit();
        writeEntry(write,e);
        evictIfNeeded(write);
        write.apply();
        return true; // in-memory mutation and asynchronous persistence queued, not disk fsync
    }
    /** Called only after a paired-editor candidate and a separate manual user action were verified. */
    synchronized boolean recordVerifiedRemote(int category,int context,java.util.List<String> verifiedWords) {
        SharedPreferences.Editor write=prefs.edit();
        boolean changed=false;
        for(String word:verifiedWords){
            LocalWordLearning.Entry e=dictionary.record(category,word,System.currentTimeMillis(),context);
            if(e==null)continue;
            changed=true;
            writeEntry(write,e);
            evictIfNeeded(write);
        }
        write.apply();
        dictionary.reset();
        return changed;
    }
    private void writeEntry(SharedPreferences.Editor write,LocalWordLearning.Entry e){
        String key=LocalWordLearning.key(e);
        write.putString(key,DictionarySnapshotCodec.row(e));
        if(e.contexts!=0)write.putString(DictionarySnapshotCodec.metadataKey(key),DictionarySnapshotCodec.metadata(e));
        else write.remove(DictionarySnapshotCodec.metadataKey(key));
    }
    private void evictIfNeeded(SharedPreferences.Editor write){
        String evicted=dictionary.evict();
        if(evicted!=null)write.remove(evicted).remove(DictionarySnapshotCodec.metadataKey(evicted));
    }
    public synchronized byte[] snapshot(){
        return DictionarySnapshotCodec.encode(dictionary.snapshot());
    }
    public synchronized boolean restore(byte[] candidate,byte[] expectedCurrent){
        if(!java.util.Arrays.equals(snapshot(),expectedCurrent))return false;
        Map<String,LocalWordLearning.Entry> rows=DictionarySnapshotCodec.decode(candidate);
        if(rows==null)return false;
        SharedPreferences.Editor write=prefs.edit().clear();
        for(LocalWordLearning.Entry e:rows.values())writeEntry(write,e);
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
        return search(query,DictionaryEntryCategory.ALL);
    }
    public synchronized java.util.List<StoredEntry> search(String query,DictionaryEntryCategory category) {
        String needle=DictionaryEntryCategory.normalizedQuery(query);
        if(needle==null||category==null)return java.util.Collections.emptyList();
        java.util.List<LocalWordLearning.Entry> entries=new java.util.ArrayList<>();
        for(LocalWordLearning.Entry e:dictionary.snapshot())
            if(category.matches(e,needle))entries.add(e);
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
            String key=LocalWordLearning.key(exact);
            if(!prefs.edit().remove(key).remove(DictionarySnapshotCodec.metadataKey(key)).commit())return false;
            return dictionary.removeExact(exact);
        }
    }
    public synchronized boolean clear() {
        if(!prefs.edit().clear().commit())return false;
        dictionary.clear();
        return true;
    }
}
