package com.liskovsoft.leankeyboard.ime;

final class ClipboardObserverPolicy {
    static boolean hasOwner(boolean ime,boolean receiver){return ime||receiver;}
    static boolean mayImport(boolean defaultIme,boolean liveOwner,boolean editorPresent,boolean editorAllowed){
        return defaultIme&&liveOwner&&(!editorPresent||editorAllowed);
    }
}
