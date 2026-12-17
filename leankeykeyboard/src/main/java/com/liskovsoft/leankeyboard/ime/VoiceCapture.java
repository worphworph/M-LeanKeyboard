package com.liskovsoft.leankeyboard.ime;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Process;
import java.io.File;
import java.io.IOException;

/** Captures PCM independently of the network. All callbacks run on the capture thread.
 * Pause closes the microphone and seals the current WAV; resume keeps the same session.
 * Natural silence can delimit a fragment, but never ends the recording session.
 */
final class VoiceCapture {
    interface Listener {
        void segment(File file, int index);
        void level(float rms);
        void paused();
        void recording();
        void finished(boolean failed);
    }

    private enum Mode { RECORD, PAUSE, STOP, CANCEL }
    private static final int FRAME = 320; // 20 ms
    private static final int MIN_SPLIT = VoiceWav.RATE * 12;
    private static final int TARGET_MAX = VoiceWav.RATE * 25;
    private static final int QUIET_SPLIT = VoiceWav.RATE / 2;
    private final Object lock = new Object();
    private final File directory;
    private final Listener listener;
    private volatile Mode mode = Mode.RECORD;
    private boolean started;
    // Only capture thread accesses the following fields.
    private VoiceWav wav;
    private File file;
    private int index;
    private int quietSamples;
    private long lastMeter;

    VoiceCapture(File directory, Listener listener) {
        this.directory = directory;
        this.listener = listener;
    }

    void start() {
        synchronized (lock) {
            if (started || mode != Mode.RECORD) return;
            started = true;
            new Thread(this::run, "MVoiceCapture").start();
        }
    }

    void pause() { change(Mode.PAUSE, Mode.RECORD); }
    void resume() { change(Mode.RECORD, Mode.PAUSE); }

    private void change(Mode next, Mode required) {
        synchronized (lock) {
            if (mode == required) {
                mode = next;
                lock.notifyAll();
            }
        }
    }

    void stop() {
        synchronized (lock) {
            if (mode == Mode.RECORD || mode == Mode.PAUSE) {
                mode = Mode.STOP;
                lock.notifyAll();
            }
        }
    }

    void cancel() {
        synchronized (lock) {
            mode = Mode.CANCEL;
            lock.notifyAll();
        }
    }

    private void run() {
        boolean failed = false;
        try {
            // Audio work is isolated from the UI thread. Do not make network calls here.
            try { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO); }
            catch (RuntimeException ignored) { }
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Voice directory unavailable");
            while (mode != Mode.CANCEL && mode != Mode.STOP) {
                if (mode == Mode.RECORD) record();
                if (mode != Mode.CANCEL) seal();
                if (mode == Mode.PAUSE) {
                    listener.level(0);
                    listener.paused();
                    synchronized (lock) {
                        while (mode == Mode.PAUSE) lock.wait();
                    }
                }
            }
            if (mode != Mode.CANCEL) seal();
        } catch (IOException | InterruptedException | RuntimeException e) {
            failed = mode != Mode.CANCEL;
            if (failed) {
                // Preserve already captured complete samples when possible; don't claim
                // that a microphone/disk failure is a successful final recording.
                try { seal(); } catch (IOException ignored) { }
            }
        } finally {
            if (wav != null) {
                try { wav.close(); } catch (IOException ignored) { }
                wav = null;
            }
            listener.level(0);
            listener.finished(failed);
        }
    }

    private void record() throws IOException {
        int min = AudioRecord.getMinBufferSize(VoiceWav.RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) throw new IOException("Unsupported microphone format");
        AudioRecord mic = null;
        try {
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, VoiceWav.RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(min * 2, VoiceWav.RATE / 2));
            if (mic.getState() != AudioRecord.STATE_INITIALIZED)
                throw new IOException("Microphone unavailable");
            if (mode != Mode.RECORD) return;
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                throw new IOException("Microphone did not start");
            listener.recording();
            short[] pcm = new short[FRAME];
            while (mode == Mode.RECORD) {
                int n = mic.read(pcm, 0, pcm.length);
                if (n < 0) throw new IOException("Microphone read failed");
                if (n == 0) {
                    // Avoid spinning on a temporarily empty input buffer.
                    try { Thread.sleep(10); }
                    catch (InterruptedException e) { throw new IOException("Interrupted", e); }
                    continue;
                }
                if (mode == Mode.CANCEL) break;
                // A read already in progress may complete just after pause/stop.
                // Keep that last frame, rather than silently dropping recorded samples.
                append(pcm, n);
            }
        } finally {
            if (mic != null) {
                try { mic.stop(); } catch (RuntimeException ignored) { }
                try { mic.release(); } catch (RuntimeException ignored) { }
            }
        }
    }

    private void append(short[] pcm, int count) throws IOException {
        double sum = 0;
        for (int i = 0; i < count; i++) {
            double v = pcm[i] / 32768.0;
            sum += v * v;
        }
        float rms = (float) Math.sqrt(sum / count);
        quietSamples = rms < .012f ? quietSamples + count : 0;
        for (int offset = 0; offset < count;) {
            if (wav == null) {
                file = new File(directory, String.format(java.util.Locale.ROOT, "%08d.wav", index));
                wav = new VoiceWav(file);
            }
            int n = Math.min(count - offset, Math.min(wav.remaining(), TARGET_MAX - wav.samples()));
            wav.append(pcm, offset, n);
            offset += n;
            if (wav.samples() >= TARGET_MAX ||
                    (wav.samples() >= MIN_SPLIT && quietSamples >= QUIET_SPLIT)) seal();
        }
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastMeter >= 80) {
            lastMeter = now;
            listener.level(rms);
        }
    }

    private void seal() throws IOException {
        if (wav == null) return;
        VoiceWav part = wav;
        File completed = file;
        int samples = part.samples();
        wav = null; file = null; quietSamples = 0;
        part.close();
        if (samples == 0) { completed.delete(); return; }
        if (mode != Mode.CANCEL) listener.segment(completed, index++);
    }
}
