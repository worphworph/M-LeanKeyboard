package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.UUID;

/** One editor-scoped cloud dictation. The main looper owns all session state.
 * Capture and HTTP run on independent threads; WAV files are retained until
 * a confirmed editor commit or explicit cancellation.
 */
final class CloudDictationSession {
    enum State { IDLE, STARTING, RECORDING, PAUSING, PAUSED, FINALIZING, ERROR, CLOSED }
    enum Error { NONE, CREDENTIAL, CAPTURE, NETWORK, NO_SPEECH, EDITOR }
    interface Listener {
        void changed();
        void level(float rms);
        boolean insert(String text);
    }

    private static final class Segment {
        final File file;
        final String id;
        String text;
        Segment(File file, String id) { this.file = file; this.id = id; }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final String token;
    private final String sessionId = UUID.randomUUID().toString();
    private final File directory;
    private final ArrayList<Segment> segments = new ArrayList<>();
    private VoiceCapture capture;
    private VoiceHttpClient request;
    private State state = State.IDLE;
    private Error error = Error.NONE;
    private int httpStatus;
    private int completed;
    private boolean captureDone = true;
    private boolean uploadBlocked;
    private boolean finishRequested;
    private boolean captureFailed;
    private boolean insertAttempted;
    private boolean cleanupStarted;

    CloudDictationSession(Context context, String token, Listener listener) {
        this.token = token;
        this.listener = listener;
        directory = new File(new File(context.getCacheDir(), "voice-drafts"), sessionId);
    }

    State state() { return state; }
    Error error() { return error; }
    int httpStatus() { return httpStatus; }
    int pendingSegments() { return segments.size() - completed; }
    boolean canRetry() {
        return state == State.ERROR && error == Error.NETWORK && captureDone && !insertAttempted;
    }

    void start() {
        if (state == State.PAUSED) {
            state = State.STARTING;
            capture.resume();
            listener.changed();
            return;
        }
        if (state != State.IDLE) return;
        if (token == null || !token.matches("[A-Za-z0-9_-]{32,256}")) {
            error = Error.CREDENTIAL; state = State.ERROR; listener.changed(); return;
        }
        captureDone = false;
        state = State.STARTING;
        capture = new VoiceCapture(directory, new VoiceCapture.Listener() {
            @Override public void segment(File file, int index) {
                main.post(() -> onSegment(file, index));
            }
            @Override public void level(float rms) {
                main.post(() -> {
                    if (state == State.RECORDING) listener.level(rms);
                });
            }
            @Override public void paused() {
                main.post(() -> {
                    if (state == State.PAUSING) {
                        state = State.PAUSED;
                        listener.level(0); listener.changed();
                    }
                });
            }
            @Override public void recording() {
                main.post(() -> {
                    if (state == State.STARTING) {
                        state = State.RECORDING; listener.changed();
                    }
                });
            }
            @Override public void finished(boolean failed) {
                main.post(() -> onCaptureFinished(failed));
            }
        });
        try { capture.start(); }
        catch (RuntimeException e) {
            captureDone = true; captureFailed = true;
            error = Error.CAPTURE; state = State.ERROR;
        }
        listener.changed();
    }

    void pause() {
        if (state != State.RECORDING) return;
        state = State.PAUSING;
        capture.pause();
        listener.level(0);
        listener.changed();
    }

    void stop() {
        if (state != State.STARTING && state != State.RECORDING &&
                state != State.PAUSING && state != State.PAUSED) return;
        finishRequested = true;
        state = State.FINALIZING;
        capture.stop();
        listener.level(0);
        listener.changed();
        maybeFinish();
    }

    /** Explicit retry only: never discard a failed segment or silently replay an ambiguous commit. */
    void retry() {
        if (!canRetry()) return;
        uploadBlocked = false; error = Error.NONE; httpStatus = 0;
        state = State.FINALIZING;
        listener.changed();
        pump();
    }

    /** Explicitly accept the successfully captured portion after a microphone failure.
     * This is not automatic: the UI must disclose that the recording was interrupted.
     */
    void finishAvailable() {
        if (state != State.ERROR || error != Error.CAPTURE || !captureDone ||
                segments.isEmpty() || insertAttempted) return;
        captureFailed = false;
        finishRequested = true;
        state = State.FINALIZING;
        if (!uploadBlocked) error = Error.NONE;
        else error = Error.NETWORK;
        listener.changed();
        pump();
    }

    private void onSegment(File file, int index) {
        if (state == State.CLOSED) return;
        if (index != segments.size()) {
            captureFailed = true;
            if (capture != null) capture.stop();
            return;
        }
        segments.add(new Segment(file, sessionId + "-" + index));
        pump();
        listener.changed();
    }

    private void onCaptureFinished(boolean failed) {
        captureDone = true;
        captureFailed |= failed;
        capture = null;
        if (state == State.CLOSED) { cleanupIfIdle(); return; }
        listener.level(0);
        if (captureFailed || !finishRequested) {
            error = Error.CAPTURE;
            state = State.ERROR;
            listener.changed();
            return;
        }
        pump();
    }

    private void pump() {
        if (state == State.CLOSED || request != null || uploadBlocked) {
            maybeFinish();
            return;
        }
        if (completed == segments.size()) {
            maybeFinish();
            return;
        }
        Segment segment = segments.get(completed);
        VoiceHttpClient client = new VoiceHttpClient();
        request = client;
        new Thread(() -> {
            String text = null;
            int status = 0;
            boolean success = false;
            try {
                text = client.transcribe(segment.file, token, segment.id);
                success = true;
            } catch (VoiceHttpClient.Failure e) {
                status = e.status;
            } catch (IOException | RuntimeException ignored) {
                // Keep the source WAV; never log text or token.
            }
            final String result = text;
            final int code = status;
            final boolean ok = success;
            main.post(() -> onUpload(client, segment, ok, result, code));
        }, "MVoiceUpload").start();
    }

    private void onUpload(VoiceHttpClient client, Segment segment, boolean ok, String text, int code) {
        if (request != client) return;
        request = null;
        if (state == State.CLOSED) { cleanupIfIdle(); return; }
        if (!ok) {
            uploadBlocked = true;
            httpStatus = code;
            if (!captureFailed) error = Error.NETWORK;
            // Capture continues independently until explicit stop/pause.
            listener.changed();
            maybeFinish();
            return;
        }
        segment.text = text;
        completed++;
        listener.changed();
        pump();
    }

    private void maybeFinish() {
        if (state == State.CLOSED || !finishRequested || !captureDone || request != null ||
                insertAttempted) return;
        if (captureFailed) {
            state = State.ERROR; error = Error.CAPTURE; listener.changed(); return;
        }
        if (uploadBlocked) {
            state = State.ERROR; error = Error.NETWORK; listener.changed(); return;
        }
        if (completed != segments.size()) return;
        StringBuilder text = new StringBuilder();
        for (Segment segment : segments) {
            if (segment.text == null) {
                state = State.ERROR; error = Error.NETWORK; listener.changed(); return;
            }
            if (segment.text.isEmpty()) continue;
            if (text.length() > 0) text.append(' ');
            text.append(segment.text);
        }
        if (text.length() == 0) {
            state = State.ERROR; error = Error.NO_SPEECH; listener.changed(); return;
        }
        // Mark before invoking the editor: even if its callback throws or closes
        // this session synchronously, no second insertion can be attempted.
        insertAttempted = true;
        boolean inserted;
        try { inserted = listener.insert(text.toString()); }
        catch (RuntimeException e) { inserted = false; }
        if (inserted) close();
        else if (state != State.CLOSED) {
            state = State.ERROR; error = Error.EDITOR; listener.changed();
        }
    }

    void close() {
        if (state == State.CLOSED) return;
        state = State.CLOSED;
        if (capture != null) capture.cancel();
        VoiceHttpClient client = request;
        if (client != null) new Thread(client::cancel, "MVoiceCancel").start();
        listener.level(0);
        cleanupIfIdle();
    }

    private void cleanupIfIdle() {
        if (state != State.CLOSED || !captureDone || request != null || cleanupStarted) return;
        cleanupStarted = true;
        segments.clear();
        new Thread(() -> {
            File[] files = directory.listFiles();
            if (files != null) for (File file : files) if (file.isFile()) file.delete();
            directory.delete();
        }, "MVoiceCleanup").start();
    }
}
