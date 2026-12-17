package com.liskovsoft.leankeyboard.ime;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

public class VoiceWavTest {
    @Test public void canonicalHeaderAndSignedSamples() throws Exception {
        File file = File.createTempFile("voice", ".wav");
        try {
            try (VoiceWav wav = new VoiceWav(file)) {
                wav.append(new short[]{1, -1, -32768, 32767}, 1, 3);
                assertEquals(3, wav.samples());
            }
            try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
                assertEquals(50, in.length());
                byte[] header = new byte[44];
                in.readFully(header);
                java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                assertEquals("RIFF", new String(header, 0, 4, "US-ASCII"));
                assertEquals(42, b.getInt(4));
                assertEquals("WAVEfmt ", new String(header, 8, 8, "US-ASCII"));
                assertEquals(16, b.getInt(16));
                assertEquals(1, b.getShort(20));
                assertEquals(1, b.getShort(22));
                assertEquals(16000, b.getInt(24));
                assertEquals(32000, b.getInt(28));
                assertEquals(2, b.getShort(32));
                assertEquals(16, b.getShort(34));
                assertEquals("data", new String(header, 36, 4, "US-ASCII"));
                assertEquals(6, b.getInt(40));
                assertEquals(255, in.readUnsignedByte());
                assertEquals(255, in.readUnsignedByte());
                assertEquals(0, in.readUnsignedByte());
                assertEquals(128, in.readUnsignedByte());
                assertEquals(255, in.readUnsignedByte());
                assertEquals(127, in.readUnsignedByte());
            }
        } finally { file.delete(); }
    }

    @Test public void rejectsOverflowWithoutChangingData() throws Exception {
        File file = File.createTempFile("voice", ".wav");
        try {
            try (VoiceWav wav = new VoiceWav(file)) {
                short[] pcm = new short[VoiceWav.MAX_SAMPLES];
                wav.append(pcm, 0, pcm.length);
                assertEquals(0, wav.remaining());
                try {
                    wav.append(new short[]{1}, 0, 1);
                    fail("Expected fragment bound");
                } catch (IOException expected) { }
                assertEquals(VoiceWav.MAX_SAMPLES, wav.samples());
            }
            assertEquals(960044, file.length());
        } finally { file.delete(); }
    }
}
