package com.liskovsoft.leankeyboard.ime;

import java.util.*;

/** Offline, explicitly typed ordinary words only. No editor text is added to this dictionary. */
final class LocalWordLearning {
    static final int MAX_WORDS = 1500;
    static final int MAX_CHARS = 96;
    static final int WORD = 0, EMAIL = 1, HOST = 2;
    private int mode = WORD;
    private int fieldContext=DictionaryWordContext.ORDINARY;
    synchronized void setMode(int next) {
        if(next!=mode){reset();mode=next;fieldContext=DictionaryWordContext.defaultFor(next);}
    }
    synchronized void setContext(int next) {
        if(!DictionaryWordContext.validField(mode,next))return;
        int effective=next==DictionaryWordContext.UNKNOWN?DictionaryWordContext.defaultFor(mode):next;
        if(effective!=fieldContext){reset();fieldContext=effective;}
    }
    static int modeFor(int type) {
        int variation=type & 0xff0;
        return variation==0x20 || variation==0xd0 ? EMAIL : variation==0x10 ? HOST : WORD;
    }
    private final Map<String, Entry> entries = new HashMap<>();
    private String pending = "";
    private boolean blocked;

    static final class Entry {
        final String word;
        final int kind;
        final int count;
        final long time;
        final int contexts;
        Entry(String word, int count, long time) {
            this(WORD,word,count,time);
        }
        Entry(int kind, String word, int count, long time) {
            this(kind,word,count,time,DictionaryWordContext.UNKNOWN);
        }
        Entry(int kind,String word,int count,long time,int contexts){
            this.kind=kind;this.word=word;this.count=count;this.time=time;this.contexts=contexts;
        }
    }
    static boolean eligible(int type, int options, CharSequence... metadata) {
        if (!EditorPreviewPolicy.allowsSuggestions(type, options, metadata)) return false;
        int v = type & 0xff0;
        // Ordinary/search/name text, recognized email and URL editors; no postal addresses,
        // passwords, email subjects or other unsupported variations.
        if (v != 0 && v != 0x40 && v != 0x50 && v != 0x60 && v != 0xa0 && v != 0xb0 && v != 0x10 && v != 0x20 && v != 0xd0) return false;
        if (metadata != null) for (CharSequence item : metadata) {
            if (item == null) continue;
            String s = item.toString().toLowerCase(Locale.ROOT);
            if (s.matches(".*(secret|token|credential|api.key|recovery|private|incognito|bank|payment|card|credit|kod).*")) return false;
            // Contact identifiers can be explicitly learned in ordinary editors; secrets remain excluded.
            if (s.matches(".*(account.number|identification.number|national.insurance|social.security|postal.address|street.address).*")) return false;
        }
        return true;
    }
    static boolean word(String s) {
        if (s == null || s.length() < 2 || s.length() > 32) return false;
        int n = 0;
        for (int i = 0; i < s.length();) {
            int cp = s.codePointAt(i); i += Character.charCount(cp);
            if (!Character.isLetter(cp)) return false;
            n++;
        }
        return n >= 2;
    }
    static boolean boundary(CharSequence a) {
        return a != null && (a.length() == 0 || Character.isWhitespace(a.charAt(a.length()-1)));
    }
    static boolean afterBoundary(CharSequence a) {
        return a != null && (a.length() == 0 || Character.isWhitespace(a.charAt(0)));
    }
    synchronized String prefix() { return blocked ? "" : pending; }
    synchronized void reset() { pending = ""; blocked = false; }
    synchronized void invalidate() { pending = ""; blocked = true; }
    synchronized boolean matches(CharSequence before, CharSequence after, boolean selection) {
        if (selection || before == null || !afterBoundary(after)) return false;
        String s = before.toString();
        return s.endsWith(pending) && boundary(s.substring(0, s.length()-pending.length()));
    }
    synchronized String acceptedKey(String key, CharSequence before, CharSequence after, boolean selection) {
        if (key != null && key.codePointCount(0,key.length()) == 1 && Character.isWhitespace(key.codePointAt(0)) && blocked) { reset(); return null; }
        if (key == null || key.codePointCount(0,key.length()) != 1 || !matches(before,after,selection)) {
            invalidate();
            return null;
        }
        int cp = key.codePointAt(0);
        if (Character.isWhitespace(cp)) {
            String result = !blocked ? normalizedForField(pending,mode) : null;
            reset(); return result;
        }
        if (blocked || !allowedChar(cp,mode) || pending.length()+key.length()>MAX_CHARS) {
            invalidate(); return null;
        }
        pending += key; return null;
    }
    synchronized boolean canCompleteEmail(String ownPrefix) {
        return mode==EMAIL && !blocked && !pending.isEmpty() && pending.equals(ownPrefix);
    }
    synchronized boolean completeEmail(String ownPrefix,String completed) {
        if(!canCompleteEmail(ownPrefix) || normalized(completed,EMAIL)==null) return false;
        pending=completed;
        return true;
    }
    synchronized String explicitCommit(CharSequence before, CharSequence after, boolean selection) {
        String result = !blocked && matches(before,after,selection) ? normalizedForField(pending,mode) : null;
        reset(); return result;
    }
    static boolean allowedChar(int cp,int mode) {
        if (mode==WORD && Character.isLetter(cp)) return true;
        if (cp>127) return false;
        if(mode==WORD)return Character.isLetterOrDigit(cp)||"@._+-:/".indexOf(cp)>=0;
        return Character.isLetterOrDigit(cp) || (mode==EMAIL ? "@._+-" : ".-:/").indexOf(cp)>=0;
    }
    /** Content shape and editor category are separate: ordinary editors may contain an address or host. */
    static int semanticKind(String s) {
        if(normalized(s,WORD)!=null)return WORD;
        if(normalized(s,EMAIL)!=null)return EMAIL;
        if(normalized(s,HOST)!=null)return HOST;
        return -1;
    }
    static String normalizedForField(String s,int field) {
        int kind=field==WORD?semanticKind(s):field;
        return kind<0?null:normalized(s,kind);
    }
    static String normalized(String s,int mode) {
        if (s==null) return null;
        if (mode==WORD) return word(s)?s:null;
        if (s.length()>MAX_CHARS || s.isEmpty()) return null;
        if (mode==EMAIL) {
            int at=s.indexOf('@');
            if (at<=0 || at!=s.lastIndexOf('@') || at>64) return null;
            String local=s.substring(0,at), h=s.substring(at+1);
            if(!local.matches("[A-Za-z0-9_+.-]+") || local.startsWith(".") || local.endsWith(".") || local.contains("..")) return null;
            return validHost(h)?local+"@"+h.toLowerCase(Locale.ROOT):null;
        }
        String h=s.replaceFirst("(?i)^https?://","");
        return validHost(h)?h.toLowerCase(Locale.ROOT):null;
    }
    static boolean validHost(String h) {
        if(h==null || h.length()>MAX_CHARS || !h.contains(".")) return false;
        String[] labels=h.split("\\.",-1);
        for(String label:labels) if(label.isEmpty() || label.length()>63 || !label.matches("[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?")) return false;
        return labels[labels.length-1].matches("[A-Za-z]{2,63}");
    }
    static String key(Entry e) { return e.kind+":"+e.word.toLowerCase(Locale.ROOT); }
    synchronized java.util.List<Entry> snapshot() { return new java.util.ArrayList<>(entries.values()); }
    synchronized void load(Entry e) {
        if (e.kind<WORD || e.kind>HOST || !DictionaryWordContext.valid(e.kind,e.contexts) || !e.word.equals(normalized(e.word,e.kind)) || e.count < 1 || e.count > 1000000 || e.time < 0) return;
        if (entries.size() < MAX_WORDS) entries.put(key(e),e);
    }
    synchronized Entry record(String w, long now) {
        return record(mode,w,now);
    }
    synchronized Entry record(int category,String w,long now) {
        return record(category,w,now,DictionaryWordContext.UNKNOWN);
    }
    synchronized Entry record(int category,String w,long now,int contexts) {
        if(category<WORD || category>HOST || !DictionaryWordContext.validField(category,contexts))return null;
        int kind=category==WORD?semanticKind(w):category;
        if(kind<0)return null;
        w=normalized(w,kind);
        if(w==null)return null;
        int membership=contexts==0?DictionaryWordContext.defaultFor(category):contexts;
        String k=kind+":"+w.toLowerCase(Locale.ROOT);
        Entry prev=entries.get(k);
        int previous=prev==null?0:DictionaryWordContext.effective(prev.kind,prev.contexts);
        int combined=previous|membership;
        if(!DictionaryWordContext.valid(kind,combined))return null;
        Entry e=new Entry(kind,w,prev==null?1:Math.min(1000000,prev.count+1),now,combined);
        entries.put(k,e); return e;
    }
    synchronized String evict() {
        if (entries.size() <= MAX_WORDS) return null;
        String k = Collections.min(entries.entrySet(), (a,b)->compareRank(a.getValue(),b.getValue())).getKey();
        entries.remove(k); return k;
    }
    private static int compareRank(Entry a, Entry b) {
        int c = Integer.compare(a.count,b.count);
        return c == 0 ? Long.compare(a.time,b.time) : c;
    }
    synchronized List<String> suggestions(String prefix,int limit) {
        List<Entry> matches = new ArrayList<>();
        if (prefix == null || prefix.isEmpty() || limit <= 0) return Collections.emptyList();
        String scheme=(mode==HOST||mode==WORD) && prefix.matches("(?i)^https?://.*") ? prefix.substring(0,prefix.indexOf("://")+3) : "";
        String p=prefix.substring(scheme.length()).toLowerCase(Locale.ROOT);
        if(p.isEmpty()) return Collections.emptyList();
        for (Entry e:entries.values()) {
            String word=e.word.toLowerCase(Locale.ROOT);
            if(DictionaryWordContext.includes(e.kind,e.contexts,fieldContext) &&
                    (scheme.isEmpty()||e.kind==HOST) && word.startsWith(p) && !word.equals(p))matches.add(e);
        }
        Collections.sort(matches,(a,b)-> { int c=compareRank(b,a); return c!=0?c:a.word.compareTo(b.word); });
        List<String> result=new ArrayList<>();
        for (int i=0;i<Math.min(limit,matches.size());i++) result.add(scheme+matches.get(i).word);
        return result;
    }
    /** Exact object identity prevents deleting an entry changed since the local list opened. */
    synchronized boolean removeExact(Entry expected) {
        if(expected==null || entries.get(key(expected))!=expected) return false;
        entries.remove(key(expected));
        return true;
    }
    synchronized void clear() { entries.clear(); reset(); }
}
