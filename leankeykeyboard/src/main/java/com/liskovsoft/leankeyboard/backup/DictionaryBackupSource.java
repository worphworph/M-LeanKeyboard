package com.liskovsoft.leankeyboard.backup;

/** Only the learned dictionary, never clipboard history, entered passwords, editor contents or tokens. */
public interface DictionaryBackupSource {
    /** Deterministic, versioned, validated snapshot bytes, sorted by stable key. */
    byte[] snapshot() throws Exception;

    /** Validate full candidate first; replace atomically only if expectedCurrent still matches.
     * Return false rather than overwrite words learned while a restore was pending. */
    boolean restore(byte[] candidate, byte[] expectedCurrent) throws Exception;
}
