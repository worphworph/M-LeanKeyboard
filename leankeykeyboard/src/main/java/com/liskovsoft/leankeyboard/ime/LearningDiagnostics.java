package com.liskovsoft.leankeyboard.ime;

/** Content-free, bounded diagnostic codes only. No editor text, metadata, or arbitrary strings. */
final class LearningDiagnostics {
    enum Event { EDITOR_ALLOWED,EDITOR_BLOCKED,CANDIDATE_VERIFIED,CANDIDATE_MISMATCH,
        CANDIDATE_TIMEOUT,CANDIDATE_CANCELLED,CANDIDATE_UNAVAILABLE,COMMIT_REJECTED,
        ACTION_REQUESTED,ACTION_ACCEPTED,ACTION_REJECTED,SAVE_QUEUED,SAVE_SKIPPED }
    enum Path { NONE,KEY,SPACE,NEXT,GO,SEARCH,DONE,SEND,PREVIOUS,ENTER,
        ENTER_FALLBACK,DOMAIN,REMOTE,SUGGESTION,HARDWARE_SPACE,HARDWARE_ENTER }
    private static final long WINDOW_MS=30000;
    private static final int LIMIT=24;
    private long started=-1;
    private int used;
    static Path editorAction(int imeOptions){
        switch(imeOptions&0xff){
            case 2:return Path.GO;
            case 3:return Path.SEARCH;
            case 4:return Path.SEND;
            case 5:return Path.NEXT;
            case 6:return Path.DONE;
            case 7:return Path.PREVIOUS;
            default:return Path.ENTER;
        }
    }
    synchronized String message(long now,Event event,Path path,int mode,int context){
        if(event==null||path==null)return null;
        if(started<0||now<started||now-started>=WINDOW_MS){started=now;used=0;}
        if(used>=LIMIT)return null;
        used++;
        String kind=mode==LocalWordLearning.WORD?"WORD":mode==LocalWordLearning.EMAIL?"EMAIL":
                mode==LocalWordLearning.HOST?"HOST":"NONE";
        String source=context==DictionaryWordContext.ORDINARY?"ORDINARY":context==DictionaryWordContext.SEARCH?"SEARCH":
                context==DictionaryWordContext.MULTILINE?"MULTILINE":context==DictionaryWordContext.EMAIL?"EMAIL":context==DictionaryWordContext.URL?"URL":"NONE";
        return "event="+event.name()+" path="+path.name()+" kind="+kind+" context="+source;
    }
}
