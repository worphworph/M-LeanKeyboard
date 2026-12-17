package com.liskovsoft.leankeyboard.ime;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** Canonical bounded PCM WAV fragment. One writer, no Android dependencies. */
final class VoiceWav implements AutoCloseable {
    static final int RATE = 16000;
    static final int MAX_SAMPLES = RATE * 30;
    private final RandomAccessFile out;
    private int samples;
    private boolean closed;

    VoiceWav(File file) throws IOException {
        out = new RandomAccessFile(file, "rw");
        try {
            out.setLength(0);
            out.write(new byte[44]);
        } catch (IOException e) {
            out.close();
            throw e;
        }
    }

    int samples() { return samples; }
    int remaining() { return MAX_SAMPLES - samples; }

    void append(short[] pcm, int offset, int count) throws IOException {
        if (closed || offset < 0 || count < 0 || offset > pcm.length - count ||
                count > remaining()) throw new IOException("Invalid PCM fragment");
        byte[] bytes = new byte[Math.min(count, 4096) * 2];
        for (int done = 0; done < count;) {
            int n = Math.min(count - done, bytes.length / 2);
            for (int i = 0; i < n; i++) {
                short value = pcm[offset + done + i];
                bytes[i * 2] = (byte) value;
                bytes[i * 2 + 1] = (byte) (value >> 8);
            }
            out.write(bytes, 0, n * 2);
            samples += n;
            done += n;
        }
    }

    private void le16(int n) throws IOException {
        out.write(n & 255); out.write((n >>> 8) & 255);
    }

    private void le32(int n) throws IOException {
        le16(n); le16(n >>> 16);
    }

    @Override public void close() throws IOException {
        if (closed) return;
        closed = true;
        try {
            int size = samples * 2;
            out.seek(0);
            out.writeBytes("RIFF"); le32(36 + size); out.writeBytes("WAVE");
            out.writeBytes("fmt "); le32(16); le16(1); le16(1);
            le32(RATE); le32(RATE * 2); le16(2); le16(16);
            out.writeBytes("data"); le32(size);
            out.setLength(44L + size);
        } finally {
            out.close();
        }
    }
}
