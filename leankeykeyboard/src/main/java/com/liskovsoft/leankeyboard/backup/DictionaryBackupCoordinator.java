package com.liskovsoft.leankeyboard.backup;

import java.security.MessageDigest;
import java.util.Arrays;

/** Pure state machine; serialized jobs only, no per-keystroke network, no remote overwrites. */
public final class DictionaryBackupCoordinator {
    public enum Outcome { BACKED_UP, UNCHANGED, RESTORED, RESTORE_REQUIRED, NOT_CONFIGURED, CANCELLED, FAILED }
    public interface Remote {
        /** Latest immutable generation, null only when a successful list proves empty. */
        String latest() throws Exception;
        byte[] read(String id) throws Exception;
        /** Create a new immutable generation, never update/delete existing content. */
        String create(byte[] ciphertext) throws Exception;
    }
    public interface Local {
        /** Atomic metadata + wrapped recovery key. Missing after reinstall means uninitialized. */
        State load() throws Exception;
        void save(State state) throws Exception;
    }
    public interface Cancel { boolean cancelled(); }
    public static final class State implements AutoCloseable {
        public final String remoteId;
        public final byte[] digest;
        public final long lastSuccessMillis;
        public final DictionaryBackupCrypto.Key key;
        public State(String remoteId,byte[] digest,long lastSuccessMillis,DictionaryBackupCrypto.Key key) {
            this.remoteId=remoteId; this.digest=digest==null?null:digest.clone();
            this.lastSuccessMillis=lastSuccessMillis; this.key=key;
        }
        @Override public void close(){ if(key!=null)key.close(); if(digest!=null)Arrays.fill(digest,(byte)0); }
    }
    private final DictionaryBackupSource source;
    private final Local local;
    private final Remote remote;
    public DictionaryBackupCoordinator(DictionaryBackupSource source,Local local,Remote remote){
        this.source=source;this.local=local;this.remote=remote;
    }

    /** Setup is explicit; existing data must be restored, never blindly replaced. */
    public synchronized Outcome initialize(char[] passphrase,Cancel stop) {
        try {
            if(stop.cancelled())return Outcome.CANCELLED;
            try(State prior=local.load()){
                if(prior!=null)return Outcome.NOT_CONFIGURED;
            }
            if(remote.latest()!=null)return Outcome.RESTORE_REQUIRED;
            if(stop.cancelled())return Outcome.CANCELLED;
            try(DictionaryBackupCrypto.Key key=DictionaryBackupCrypto.create(passphrase)){
                local.save(new State(null,null,0,key));
            }
            return Outcome.UNCHANGED;
        }catch(Exception e){return Outcome.FAILED;}
        finally{if(passphrase!=null)Arrays.fill(passphrase,'\0');}
    }

    /** Scheduler invokes once daily; unchanged automatic jobs return BEFORE any network. */
    public synchronized Outcome sync(boolean manual,long now,Cancel stop) {
        byte[] snapshot=null,encrypted=null,check=null,hash=null;
        try(State state=local.load()){
            if(state==null||state.key==null)return Outcome.NOT_CONFIGURED;
            if(stop.cancelled())return Outcome.CANCELLED;
            snapshot=source.snapshot();
            if(snapshot==null||snapshot.length<1||snapshot.length>DictionaryBackupCrypto.MAX_PAYLOAD)return Outcome.FAILED;
            hash=DictionaryBackupCrypto.digest(snapshot);
            boolean dirty=state.digest==null||!MessageDigest.isEqual(hash,state.digest);
            if(!dirty&&!manual)return Outcome.UNCHANGED;
            String previous=remote.latest();
            if(!(state.remoteId==null?previous==null:state.remoteId.equals(previous)))return Outcome.RESTORE_REQUIRED;
            if(!dirty)return Outcome.UNCHANGED; // manual verifies, never uploads equal content
            if(stop.cancelled())return Outcome.CANCELLED;
            encrypted=DictionaryBackupCrypto.encrypt(state.key,snapshot);
            if(stop.cancelled())return Outcome.CANCELLED;
            String id=remote.create(encrypted);
            if(id==null||id.isEmpty()||id.equals(previous))return Outcome.FAILED;
            if(stop.cancelled())return Outcome.CANCELLED;
            check=remote.read(id);
            if(!MessageDigest.isEqual(encrypted,check))return Outcome.FAILED;
            // A competing new generation is never overwritten; require explicit recovery.
            if(!id.equals(remote.latest()))return Outcome.RESTORE_REQUIRED;
            if(stop.cancelled())return Outcome.CANCELLED;
            local.save(new State(id,hash,now,state.key));
            return Outcome.BACKED_UP;
        }catch(Exception e){return Outcome.FAILED;}
        finally{wipe(snapshot);wipe(encrypted);wipe(check);wipe(hash);}
    }

    /** Explicit confirmation only; decrypt/authenticate before asking the dictionary to replace anything. */
    public synchronized Outcome restore(char[] passphrase,boolean confirmed,long now,Cancel stop) {
        byte[] old=null,encrypted=null,candidate=null,hash=null;
        try {
            if(!confirmed)return Outcome.RESTORE_REQUIRED;
            if(stop.cancelled())return Outcome.CANCELLED;
            old=source.snapshot();
            String id=remote.latest();
            if(id==null)return Outcome.NOT_CONFIGURED;
            encrypted=remote.read(id);
            try(DictionaryBackupCrypto.Key key=DictionaryBackupCrypto.recover(passphrase,encrypted)){
                candidate=DictionaryBackupCrypto.decrypt(key,encrypted);
                if(stop.cancelled())return Outcome.CANCELLED;
                if(!id.equals(remote.latest()))return Outcome.RESTORE_REQUIRED;
                if(!source.restore(candidate,old))return Outcome.RESTORE_REQUIRED;
                hash=DictionaryBackupCrypto.digest(candidate);
                local.save(new State(id,hash,now,key));
                return Outcome.RESTORED;
            }
        }catch(Exception e){return Outcome.FAILED;}
        finally{if(passphrase!=null)Arrays.fill(passphrase,'\0');wipe(old);wipe(encrypted);wipe(candidate);wipe(hash);}
    }
    private static void wipe(byte[] data){if(data!=null)Arrays.fill(data,(byte)0);}
}
