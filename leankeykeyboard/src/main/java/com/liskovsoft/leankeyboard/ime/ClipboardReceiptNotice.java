package com.liskovsoft.leankeyboard.ime;

import java.util.LinkedHashSet;
import java.util.Iterator;

/** Main-thread, bounded dedupe for success notices; only opaque message IDs, never content. */
final class ClipboardReceiptNotice {
    // Relay sessions accept at most 512 receipts. A fresh service/session cannot replay an
    // old pending message; this also handles recent IDs across receiver reconnects.
    private static final int MAX_IDS=512;
    private final LinkedHashSet<String> seen=new LinkedHashSet<>();
    boolean claim(String messageId, boolean copied){
        if(!copied||messageId==null||!messageId.matches("[A-Za-z0-9_-]{16,80}"))return false;
        if(!seen.add(messageId))return false;
        if(seen.size()>MAX_IDS){
            Iterator<String> iterator=seen.iterator();iterator.next();iterator.remove();
        }
        return true;
    }
}
