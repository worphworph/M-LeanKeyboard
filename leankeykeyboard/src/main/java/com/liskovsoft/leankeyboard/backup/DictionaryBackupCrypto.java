package com.liskovsoft.leankeyboard.backup;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Versioned authenticated encrypted envelope. The recovery passphrase is never persisted. */
public final class DictionaryBackupCrypto {
    public static final int MAX_PAYLOAD = 256 * 1024;
    public static final int MAX_ENVELOPE = MAX_PAYLOAD + 53;
    private static final int MAGIC = 0x4d4c4442; // MLDB
    private static final byte VERSION = 1;
    private static final int ITERATIONS = 600000, SALT = 16, NONCE = 12, HEADER = 37, TAG = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Stable randomly salted recovery key, wrapped locally by Android Keystore; destroy when finished. */
    public static final class Key implements AutoCloseable {
        private final byte[] salt, bytes;
        private boolean closed;
        private Key(byte[] salt, byte[] bytes) { this.salt = salt.clone(); this.bytes = bytes.clone(); }
        byte[] wrappedPayload() {
            if (closed) throw new IllegalStateException("key_closed");
            return ByteBuffer.allocate(48).put(salt).put(bytes).array();
        }
        static Key fromWrappedPayload(byte[] data) {
            if(data.length != 48) throw new IllegalArgumentException("invalid_key");
            return new Key(Arrays.copyOfRange(data,0,16), Arrays.copyOfRange(data,16,48));
        }
        @Override public void close() { Arrays.fill(bytes,(byte)0); closed=true; }
    }

    public static Key create(char[] passphrase) throws GeneralSecurityException {
        byte[] salt = new byte[SALT]; RANDOM.nextBytes(salt);
        return derive(passphrase,salt);
    }

    public static Key recover(char[] passphrase, byte[] envelope) throws GeneralSecurityException {
        validateHeader(envelope);
        return derive(passphrase,Arrays.copyOfRange(envelope,9,25));
    }

    private static Key derive(char[] passphrase, byte[] salt) throws GeneralSecurityException {
        if(passphrase == null || passphrase.length < 12 || passphrase.length > 256)
            throw new GeneralSecurityException("invalid_recovery_passphrase");
        PBEKeySpec spec = new PBEKeySpec(passphrase,salt,ITERATIONS,256);
        byte[] raw=null;
        try {
            raw=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return new Key(salt,raw);
        } finally { spec.clearPassword(); if(raw!=null) Arrays.fill(raw,(byte)0); }
    }
    public static byte[] encrypt(Key key, byte[] payload) throws GeneralSecurityException {
        if(key.closed || payload == null || payload.length < 1 || payload.length > MAX_PAYLOAD)
            throw new GeneralSecurityException("invalid_payload");
        byte[] nonce=new byte[NONCE]; RANDOM.nextBytes(nonce);
        byte[] header=ByteBuffer.allocate(HEADER).putInt(MAGIC).put(VERSION)
                .putInt(ITERATIONS).put(key.salt).put(nonce).array();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key.bytes,"AES"),new GCMParameterSpec(128,nonce));
        cipher.updateAAD(header);
        byte[] data=cipher.doFinal(payload);
        return ByteBuffer.allocate(header.length+data.length).put(header).put(data).array();
    }
    public static byte[] decrypt(Key key, byte[] envelope) throws GeneralSecurityException {
        validateHeader(envelope);
        if(key.closed || !MessageDigest.isEqual(key.salt,Arrays.copyOfRange(envelope,9,25)))
            throw new GeneralSecurityException("backup_key_mismatch");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key.bytes,"AES"),
                new GCMParameterSpec(128,Arrays.copyOfRange(envelope,25,37)));
        cipher.updateAAD(envelope,0,HEADER);
        return cipher.doFinal(envelope,HEADER,envelope.length-HEADER);
    }
    private static void validateHeader(byte[] envelope) throws GeneralSecurityException {
        if(envelope==null || envelope.length<HEADER+TAG+1 || envelope.length>MAX_ENVELOPE)
            throw new GeneralSecurityException("invalid_backup_size");
        ByteBuffer in=ByteBuffer.wrap(envelope);
        if(in.getInt()!=MAGIC || in.get()!=VERSION || in.getInt()!=ITERATIONS)
            throw new GeneralSecurityException("unsupported_backup_format");
    }
    static byte[] digest(byte[] payload) throws GeneralSecurityException {
        return MessageDigest.getInstance("SHA-256").digest(payload);
    }
}
