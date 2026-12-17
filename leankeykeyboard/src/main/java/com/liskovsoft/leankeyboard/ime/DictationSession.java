package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;

/** One editor-scoped draft, with a fresh recognizer and generation for every segment. */
final class DictationSession {
    enum State { IDLE, RECORDING, PAUSING, PAUSED, FINALIZING, ERROR }
    interface Listener {
        void changed();
        void level(float rms);
        boolean insert(String text);
    }

    private static final int MAX_DRAFT = 32768;
    private static final long FINAL_TIMEOUT = 4500;
    private static final long START_TIMEOUT = 12000;
    private static final long SEGMENT_LIMIT = 55000;
    private final Context context;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private int generation;
    private State state = State.IDLE;
    private String language;
    private final StringBuilder draft = new StringBuilder();
    private String partial = "";
    private int error;
    private int emptySegments;
    private boolean active = true;
    private boolean partialRetained;

    DictationSession(Context context, String language, Listener listener) {
        this.context = context;
        this.language = language;
        this.listener = listener;
    }

    State state() { return state; }
    String language() { return language; }
    int error() { return error; }
    boolean partialRetained() { return partialRetained; }
    String text() { return joined(draft.toString(), partial); }

    private static String joined(String left, String right) {
        if (left.isEmpty()) return right;
        if (right.isEmpty()) return left;
        return left + " " + right;
    }

    private void append(String value) {
        if (value == null || value.trim().isEmpty()) return;
        String combined = joined(draft.toString(), value.trim());
        if (combined.length() > MAX_DRAFT) combined = combined.substring(0, MAX_DRAFT);
        draft.setLength(0);
        draft.append(combined);
    }

    private boolean current(int token) { return active && generation == token; }

    void start() {
        if (!active || (state != State.IDLE && state != State.PAUSED && state != State.ERROR)) return;
        emptySegments = 0;
        startSegment();
    }

    private void startSegment() {
        if (!active || draft.length() >= MAX_DRAFT) return;
        destroyRecognizer();
        partial = "";
        error = 0;
        state = State.RECORDING;
        listener.changed();
        int token = generation;
        try {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                fail(SpeechRecognizer.ERROR_CLIENT);
                return;
            }
            recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            recognizer.setRecognitionListener(new SegmentListener(token));
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            handler.postDelayed(() -> {
                if (current(token) && state == State.RECORDING) fail(SpeechRecognizer.ERROR_CLIENT);
            }, START_TIMEOUT);
            recognizer.startListening(intent);
        } catch (RuntimeException e) {
            fail(SpeechRecognizer.ERROR_CLIENT);
        }
    }

    void switchLanguage() {
        if (!active || (state != State.IDLE && state != State.PAUSED && state != State.ERROR)) return;
        language = "pl-PL".equals(language) ? "en-GB" : "pl-PL";
        listener.changed();
    }

    void pause() {
        if (state != State.RECORDING) return;
        requestFinal(State.PAUSING);
    }

    void insert() {
        if (!active) return;
        if (state == State.RECORDING) requestFinal(State.FINALIZING);
        else if (state == State.PAUSED || state == State.ERROR || state == State.IDLE) insertDraft();
    }

    private void requestFinal(State target) {
        state = target;
        listener.level(0);
        listener.changed();
        int token = generation;
        handler.removeCallbacksAndMessages(null);
        if (recognizer == null) {
            finishSegment(null, false);
            return;
        }
        handler.postDelayed(() -> {
            if (current(token) && state == target) finishSegment(null, true);
        }, FINAL_TIMEOUT);
        try {
            if (recognizer != null) recognizer.stopListening();
            else finishSegment(null, true);
        } catch (RuntimeException e) {
            if (current(token)) finishSegment(null, true);
        }
    }

    private void finishSegment(String finalText, boolean fallback) {
        State before = state;
        String value = finalText == null ? "" : finalText.trim();
        if (value.isEmpty() && !partial.isEmpty()) {
            value = partial;
            partialRetained = true;
        }
        append(value);
        partial = "";
        destroyRecognizer();
        listener.level(0);
        if (before == State.FINALIZING) {
            state = State.PAUSED;
            listener.changed();
            // A timeout or recognition error preserves the partial for review, never auto-inserts it.
            if (!fallback && !partialRetained) insertDraft();
        } else if (before == State.PAUSING || fallback || draft.length() >= MAX_DRAFT) {
            state = State.PAUSED;
            listener.changed();
        } else {
            emptySegments = value.isEmpty() ? emptySegments + 1 : 0;
            if (emptySegments >= 2) {
                state = State.PAUSED;
                listener.changed();
                return;
            }
            state = State.RECORDING;
            listener.changed();
            final int token = generation;
            handler.postDelayed(() -> {
                if (current(token) && state == State.RECORDING) startSegment();
            }, 350);
        }
    }

    private void fail(int code) {
        if (!partial.isEmpty()) {
            append(partial);
            partial = "";
            partialRetained = true;
        }
        destroyRecognizer();
        error = code;
        state = State.ERROR;
        listener.level(0);
        listener.changed();
    }

    private void insertDraft() {
        String value = draft.toString();
        if (value.isEmpty()) return;
        if (listener.insert(value)) close();
        else {
            state = State.ERROR;
            error = SpeechRecognizer.ERROR_CLIENT;
            listener.changed();
        }
    }

    void close() {
        active = false;
        destroyRecognizer();
        state = State.IDLE;
        partial = "";
        draft.setLength(0);
        listener.level(0);
    }

    private void destroyRecognizer() {
        ++generation;
        handler.removeCallbacksAndMessages(null);
        SpeechRecognizer old = recognizer;
        recognizer = null;
        if (old != null) {
            try { old.cancel(); } catch (RuntimeException ignored) {}
            try { old.destroy(); } catch (RuntimeException ignored) {}
        }
    }

    private final class SegmentListener implements RecognitionListener {
        private final int token;
        SegmentListener(int token) { this.token = token; }
        private String first(Bundle data) {
            ArrayList<String> values = data == null ? null : data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            return values == null || values.isEmpty() || values.get(0) == null ? "" : values.get(0).trim();
        }
        private void armSegmentLimit() {
            if (!current(token) || state != State.RECORDING) return;
            handler.removeCallbacksAndMessages(null);
            handler.postDelayed(() -> {
                if (current(token) && state == State.RECORDING) requestFinal(State.PAUSING);
            }, SEGMENT_LIMIT);
        }
        @Override public void onReadyForSpeech(Bundle data) { armSegmentLimit(); }
        @Override public void onBeginningOfSpeech() { armSegmentLimit(); }
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEvent(int type, Bundle data) {}
        @Override public void onRmsChanged(float rms) {
            if (current(token) && state == State.RECORDING) listener.level(rms);
        }
        @Override public void onPartialResults(Bundle data) {
            if (!current(token)) return;
            String value = first(data);
            if (!value.isEmpty()) {
                partial = value.substring(0, Math.min(value.length(), Math.max(0, MAX_DRAFT - draft.length())));
                listener.changed();
            }
        }
        @Override public void onEndOfSpeech() {
            if (!current(token)) return;
            listener.level(0);
            if (state == State.RECORDING) {
                handler.removeCallbacksAndMessages(null);
                handler.postDelayed(() -> {
                    if (current(token) && state == State.RECORDING) finishSegment(null, true);
                }, FINAL_TIMEOUT);
            }
        }
        @Override public void onResults(Bundle data) {
            if (current(token)) finishSegment(first(data), false);
        }
        @Override public void onError(int code) {
            if (!current(token)) return;
            if (state == State.PAUSING || state == State.FINALIZING) {
                finishSegment(null, true);
            } else if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                finishSegment(null, true);
            } else fail(code);
        }
    }
}
