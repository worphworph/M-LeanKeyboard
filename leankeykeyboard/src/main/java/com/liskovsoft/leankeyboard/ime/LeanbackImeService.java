package com.liskovsoft.leankeyboard.ime;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.Intent;
import android.inputmethodservice.InputMethodService;
import android.os.Build.VERSION;
import android.os.Handler;
import android.os.Message;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import androidx.core.text.BidiFormatter;
import com.liskovsoft.leankeykeyboard.R;
import com.liskovsoft.leankeyboard.ime.LeanbackKeyboardController.InputListener;
import com.liskovsoft.leankeyboard.utils.LeanKeyPreferences;

public class LeanbackImeService extends KeyMapperImeService {
    private static final String TAG = LeanbackImeService.class.getSimpleName();
    private static final boolean DEBUG = false;
    public static final String IME_CLOSE = "com.google.android.athome.action.IME_CLOSE";
    public static final String IME_OPEN = "com.google.android.athome.action.IME_OPEN";
    public static final int MAX_SUGGESTIONS = 10;
    static final int MODE_FREE_MOVEMENT = 1;
    static final int MODE_TRACKPAD_NAVIGATION = 0;
    private static final int MSG_SUGGESTIONS_CLEAR = 123;
    private static final int SUGGESTIONS_CLEAR_DELAY = 1000;
    private boolean mEnterSpaceBeforeCommitting;
    private View mInputView;
    private LeanbackKeyboardController mKeyboardController;
    private boolean mShouldClearSuggestions = true;
    private LeanbackSuggestionsFactory mSuggestionsFactory;
    private LocalWordStore mLocalWordStore;
    private int mLearningSelectionStart = -1, mLearningSelectionEnd = -1;

    private boolean learningAllowed() {
        EditorInfo info = getCurrentInputEditorInfo();
        LeanKeyPreferences prefs = LeanKeyPreferences.instance(this);
        return mRelayViewActive && prefs.getLocalLearningEnabled() && prefs.getSuggestionsEnabled()
                && info != null && LocalWordLearning.eligible(info.inputType, info.imeOptions, info.fieldName, info.hintText, info.label, info.privateImeOptions);
    }

    private LocalWordStore words() {
        if (mLocalWordStore == null) mLocalWordStore = LocalWordStore.get(this);
        EditorInfo info=getCurrentInputEditorInfo();
        if (info!=null) mLocalWordStore.dictionary.setMode(LocalWordLearning.modeFor(info.inputType));
        return mLocalWordStore;
    }

    private void resetLearning() {
        if (mLocalWordStore != null) mLocalWordStore.dictionary.reset();
    }
    private void invalidateLearning() {
        if (mLocalWordStore != null) mLocalWordStore.dictionary.invalidate();
    }
    private boolean selection(InputConnection c) {
        CharSequence selected = c.getSelectedText(0);
        return (selected != null && selected.length() > 0)
                || (mLearningSelectionStart >= 0 && mLearningSelectionEnd >= 0 && mLearningSelectionStart != mLearningSelectionEnd);
    }
    private void commitTypedKey(InputConnection c, int keyCode, CharSequence text) {
        boolean eligible = learningAllowed() && keyCode != LeanbackKeyboardView.NOT_A_KEY && text != null
                && text.toString().codePointCount(0, text.length()) == 1;
        CharSequence before = null, after = null;
        boolean selected = true;
        if (eligible) {
            try {
                before = c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1, 0);
                after = c.getTextAfterCursor(1, 0);
                selected = selection(c);
            } catch(RuntimeException ignored) { eligible = false; }
        }
        boolean accepted = c.commitText(text, 1);
        if (!eligible || !accepted) { invalidateLearning(); return; }
        try {
            CharSequence actual = c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1, 0);
            if (actual == null || before == null) { invalidateLearning(); return; }
            String expected=before.toString()+text;
            if(expected.length()>LocalWordLearning.MAX_CHARS+1) expected=expected.substring(expected.length()-LocalWordLearning.MAX_CHARS-1);
            if(!actual.toString().equals(expected)) { invalidateLearning(); return; }
            words().record(words().dictionary.acceptedKey(text.toString(),before,after,selected));
        } catch(RuntimeException ignored) { invalidateLearning(); }
    }
    private String completedLearningWord(InputConnection c) {
        if (!learningAllowed() || mLocalWordStore == null) { resetLearning(); return null; }
        try {
            return words().dictionary.explicitCommit(c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),
                    c.getTextAfterCursor(1,0),selection(c));
        } catch(RuntimeException ignored) { invalidateLearning(); return null; }
    }
    private void refreshSuggestionRows() {
        java.util.List<String> learned = java.util.Collections.emptyList();
        if (learningAllowed() && mLocalWordStore != null) {
            try {
                InputConnection c = getCurrentInputConnection();
                LocalWordLearning d = words().dictionary;
                if (c != null && !d.prefix().isEmpty() && d.matches(c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),
                        c.getTextAfterCursor(1,0),selection(c))) {
                    learned = d.suggestions(d.prefix(),4);
                }
            } catch(RuntimeException ignored) { invalidateLearning(); }
        }
        mKeyboardController.updateSuggestions(mSuggestionsFactory.getSuggestions(learned));
    }
    private void selectLearned(InputConnection c, CharSequence suggestion) {
        if (!learningAllowed() || mLocalWordStore == null) return;
        LocalWordLearning d = words().dictionary;
        try {
            String prefix = d.prefix();
            if (prefix.isEmpty() || !d.suggestions(prefix,4).contains(suggestion.toString())
                    || !d.matches(c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),c.getTextAfterCursor(1,0),selection(c))) return;
            c.beginBatchEdit();
            try {
                String value=suggestion.toString();
                boolean accepted;
                if (value.startsWith(prefix)) accepted=c.commitText(value.substring(prefix.length()),1);
                else accepted=c.deleteSurroundingText(prefix.length(),0) && c.commitText(suggestion,1);
                if (accepted) words().record(value);
            } finally { c.endBatchEdit(); }
        } catch(RuntimeException ignored) {}
        finally { invalidateLearning(); }
    }
    public static final String COMMAND_RESTART = "restart";
    private boolean mForceShowKbd;
    private ClipboardHistory mClipboardHistory;
    private long mEditorGeneration;
    private RelayReceiver mRelayReceiver;
    private String mRelayState = "idle";
    private boolean mRelayViewActive;

    String relayState() { return mRelayState; }

    void ensureRelay(boolean pairing) {
        if (!mRelayViewActive || !canDictate() || mRelayReceiver != null) return;
        try {
            RelayIdentity identity = RelayIdentity.get(this);
            if (!pairing && !identity.isPaired()) return;
            final long generation = mEditorGeneration;
            mRelayState = "connecting";
            mRelayReceiver = new RelayReceiver(this, identity, state -> {
                if (generation != mEditorGeneration || !mRelayViewActive) return;
                mRelayState = state;
                if ("error".equals(state) || "expired".equals(state) || "uncertain".equals(state)) {
                    if (mRelayReceiver != null) mRelayReceiver.close();
                    mRelayReceiver = null;
                    if (!"uncertain".equals(state)) mHandler.postDelayed(() -> {
                        if (generation == mEditorGeneration && mRelayViewActive) ensureRelay(false);
                    }, 5000);
                }
            });
            mRelayReceiver.start();
        } catch (RuntimeException e) { mRelayState = "error"; }
    }

    private void stopRelay() {
        if (mRelayReceiver != null) mRelayReceiver.close();
        mRelayReceiver = null;
        mRelayState = "idle";
    }

    @SuppressLint("HandlerLeak")
    private final Handler mHandler = new Handler() {
        public void handleMessage(Message msg) {
            if (msg.what == MSG_SUGGESTIONS_CLEAR && mShouldClearSuggestions) {
                mSuggestionsFactory.clearSuggestions();
                if (mRelayViewActive) {
                    refreshSuggestionRows();
                    requestPreviewRefresh();
                }
                mShouldClearSuggestions = false;
            }

        }
    };

    private final Runnable previewRefresh = () -> {
        if (mRelayViewActive && mKeyboardController != null) mKeyboardController.refreshInputPreview();
    };

    private void requestPreviewRefresh() {
        mHandler.removeCallbacks(previewRefresh);
        if (mRelayViewActive) mHandler.postDelayed(previewRefresh, 24);
    }

    private InputListener mInputListener = this::handleTextEntry;

    @SuppressLint("NewApi")
    @SuppressWarnings("deprecation")
    public LeanbackImeService() {
        if (VERSION.SDK_INT < 21 && !enableHardwareAcceleration()) {
            Log.w("LbImeService", "Could not enable hardware acceleration");
        }
    }

    @Override
    public void onCreate() {
        //setupDensity();
        super.onCreate();

        Log.d(TAG, "onCreate");

        initSettings();
        ClipboardRelayService.ensureStarted(this, false);
    }

    private void setupDensity() {
        if (LeanKeyPreferences.instance(this).getEnlargeKeyboard()) {
            DisplayMetrics metrics = LeanbackUtils.createMetricsFrom(this, 1.3f);

            if (metrics != null) {
                getResources().getDisplayMetrics().setTo(metrics);
            }
        }
    }

    private void initSettings() {
        LeanKeyPreferences prefs = LeanKeyPreferences.instance(this);
        mForceShowKbd = prefs.getForceShowKeyboard();

        if (mKeyboardController != null) {
            mKeyboardController.setSuggestionsEnabled(prefs.getSuggestionsEnabled());
        }
    }

    private void clearSuggestionsDelayed() {
        if (!mSuggestionsFactory.shouldSuggestionsAmend()) {
            mHandler.removeMessages(MSG_SUGGESTIONS_CLEAR);
            mShouldClearSuggestions = true;
            mHandler.sendEmptyMessageDelayed(MSG_SUGGESTIONS_CLEAR, SUGGESTIONS_CLEAR_DELAY);
        }

    }

    boolean isClipboardHistoryAllowed() {
        EditorInfo info = getCurrentInputEditorInfo();
        if (info == null || getCurrentInputConnection() == null) return false;
        int type = info.inputType;
        int cls = type & InputType.TYPE_MASK_CLASS;
        int variation = type & InputType.TYPE_MASK_VARIATION;
        if (cls == InputType.TYPE_NULL || (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        if (cls == InputType.TYPE_CLASS_TEXT) {
            return variation != InputType.TYPE_TEXT_VARIATION_PASSWORD
                    && variation != InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    && variation != InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
        }
        return cls != InputType.TYPE_CLASS_NUMBER || variation != InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    }

    boolean isClipboardPanelAllowed() {
        EditorInfo info = getCurrentInputEditorInfo();
        if (info == null) return true;
        if ((info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        int cls=info.inputType & InputType.TYPE_MASK_CLASS;
        int variation=info.inputType & InputType.TYPE_MASK_VARIATION;
        if (cls==InputType.TYPE_CLASS_TEXT) return variation!=InputType.TYPE_TEXT_VARIATION_PASSWORD
                && variation!=InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD && variation!=InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD;
        return cls!=InputType.TYPE_CLASS_NUMBER || variation!=InputType.TYPE_NUMBER_VARIATION_PASSWORD;
    }
    boolean copyHistoryText(String text) {
        if (!isClipboardPanelAllowed() || !ClipboardHistory.valid(text)) return false;
        try {
            clipboardManager().setPrimaryClip(ClipData.newPlainText("",text));
        } catch (RuntimeException ignored) { return false; }
        try { clipboardHistory().record(text); } catch (RuntimeException ignored) {}
        return true;
    }

    private ClipboardManager clipboardManager() {
        return (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
    }

    private boolean isSensitiveClip(ClipDescription description) {
        return Build.VERSION.SDK_INT >= 24 && description != null && description.getExtras() != null
                && description.getExtras().getBoolean("android.content.extra.IS_SENSITIVE", false);
    }

    private long selectionGeneration = -1;
    private int selectionAnchor, selectionEdge, selectionOriginalStart, selectionOriginalEnd;

    private android.view.inputmethod.ExtractedText selectionSnapshot() {
        if (!canDictate()) return null;
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return null;
        android.view.inputmethod.ExtractedTextRequest request = new android.view.inputmethod.ExtractedTextRequest();
        request.hintMaxChars = 4096;
        try {
            android.view.inputmethod.ExtractedText result = connection.getExtractedText(request, 0);
            if (result == null || result.text == null || result.startOffset < 0
                    || result.partialStartOffset >= 0 || result.selectionStart < 0 || result.selectionEnd < 0
                    || result.selectionStart > result.text.length() || result.selectionEnd > result.text.length()) return null;
            return result;
        } catch (RuntimeException e) { return null; }
    }

    boolean selectAllText() {
        invalidateLearning();
        if (!canDictate()) return false;
        InputConnection connection = getCurrentInputConnection();
        try {
            return connection != null && connection.performContextMenuAction(android.R.id.selectAll);
        } catch (RuntimeException e) { return false; }
    }

    boolean beginTextSelection() {
        invalidateLearning();
        android.view.inputmethod.ExtractedText text = selectionSnapshot();
        if (text == null) return false;
        selectionGeneration = mEditorGeneration;
        selectionAnchor = selectionOriginalStart = text.startOffset + text.selectionStart;
        selectionEdge = selectionOriginalEnd = text.startOffset + text.selectionEnd;
        return true;
    }

    boolean extendTextSelection(int direction) {
        invalidateLearning();
        if (selectionGeneration != mEditorGeneration || (direction != -1 && direction != 1)) return false;
        android.view.inputmethod.ExtractedText text = selectionSnapshot();
        if (text == null) return false;
        int start = text.startOffset + text.selectionStart, end = text.startOffset + text.selectionEnd;
        if (Math.min(start, end) != Math.min(selectionAnchor, selectionEdge)
                || Math.max(start, end) != Math.max(selectionAnchor, selectionEdge)) return false;
        int index = selectionEdge - text.startOffset;
        if (index < 0 || index > text.text.length()) return false;
        if (direction < 0 && index == 0 || direction > 0 && index == text.text.length()) return true;
        int next = text.startOffset + Character.offsetByCodePoints(text.text, index, direction);
        InputConnection connection = getCurrentInputConnection();
        try {
            if (connection == null || !connection.setSelection(Math.min(selectionAnchor, next), Math.max(selectionAnchor, next))) return false;
            selectionEdge = next;
            return true;
        } catch (RuntimeException e) { return false; }
    }

    void endTextSelection(boolean cancel) {
        boolean current = selectionGeneration == mEditorGeneration && canDictate();
        selectionGeneration = -1;
        if (current && cancel) {
            InputConnection connection = getCurrentInputConnection();
            try {
                if (connection != null) connection.setSelection(selectionOriginalStart, selectionOriginalEnd);
            } catch (RuntimeException ignored) {}
        }
    }

    private void deletePreviousWord(InputConnection connection) {
        try {
            if (!isClipboardHistoryAllowed()) {
                // Do not extract password or unsupported terminal contents.
                connection.deleteSurroundingText(1, 0);
                return;
            }
            CharSequence selected = connection.getSelectedText(0);
            if (selected != null && selected.length() > 0) {
                connection.commitText("", 1);
                return;
            }
            CharSequence before = connection.getTextBeforeCursor(1024, 0);
            if (before == null) return;
            int count = WordDeleteRange.charsToDelete(before);
            if (count > 0) connection.deleteSurroundingText(count, 0);
        } catch (RuntimeException ignored) {
            // Unsupported editor: no blind retry or extra deletion.
        }
    }

    private void deleteCurrentLine(InputConnection connection) {
        try {
            if (!isClipboardHistoryAllowed()) return;
            CharSequence selected = connection.getSelectedText(0);
            if (selected != null && selected.length() > 0) return;
            CharSequence before = connection.getTextBeforeCursor(4096, 0);
            CharSequence after = connection.getTextAfterCursor(4096, 0);
            if (before == null || after == null) return;
            int left = WordDeleteRange.lineBefore(before);
            int right = WordDeleteRange.lineAfter(after);
            // Avoid claiming a complete line when the window was truncated.
            if ((left == 4096 && before.length() == 4096)
                    || (right == 4096 && after.length() == 4096)) return;
            if (left > 0 || right > 0) connection.deleteSurroundingText(left, right);
        } catch (RuntimeException ignored) {
            // Unsupported editor: do not retry or delete blindly.
        }
    }

    boolean copySelectedText() {
        invalidateLearning();
        try {
            InputConnection connection = getCurrentInputConnection();
            CharSequence selection = connection == null ? null : connection.getSelectedText(0);
            ClipboardManager manager = clipboardManager();
            if (manager == null || selection == null || selection.length() == 0) return false;
            String text = selection.toString();
            ClipData clip = ClipData.newPlainText("", text);
            if (!isClipboardHistoryAllowed() && android.os.Build.VERSION.SDK_INT >= 24) {
                android.os.PersistableBundle extras = new android.os.PersistableBundle();
                extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
                clip.getDescription().setExtras(extras);
            }
            manager.setPrimaryClip(clip);
            if (isClipboardHistoryAllowed()) clipboardHistory().record(text);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    void pasteClipboard(InputListener listener) {
        invalidateLearning();
        ClipboardManager manager = clipboardManager();
        if (manager == null || listener == null || getCurrentInputConnection() == null) return;
        try {
            ClipData clip = manager.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return;
            CharSequence value = clip.getItemAt(0).getText();
            if (value == null || value.length() == 0) return;
            String text = value.toString();
            if (isClipboardHistoryAllowed() && !isSensitiveClip(clip.getDescription())) {
                clipboardHistory().record(text);
            }
            listener.onEntry(InputListener.ENTRY_TYPE_STRING, LeanbackKeyboardView.NOT_A_KEY, text);
        } catch (RuntimeException ignored) {
            // Clipboard unavailable or editor no longer active.
        }
    }

    boolean pasteHistoryText(long generation, String text) {
        invalidateLearning();
        if (generation != mEditorGeneration || !isClipboardHistoryAllowed() || !ClipboardHistory.valid(text)) return false;
        if (getCurrentInputConnection() == null || !copyHistoryText(text)) return false;
        // Android/WebView may accept commitText without actually updating the editor.
        // Stage the item explicitly and invoke the native Paste action exactly once,
        // after the caller removes the history panel. Never replay uncertain edits.
        mHandler.postDelayed(() -> {
            if (generation != mEditorGeneration || !mRelayViewActive || !isClipboardHistoryAllowed()) {
                Log.i(TAG, "history paste: editor changed");
                showHistoryPasteFailure();
                return;
            }
            InputConnection connection = getCurrentInputConnection();
            if (connection == null) {
                Log.i(TAG, "history paste: missing input connection");
                showHistoryPasteFailure();
                return;
            }
            try {
                ClipboardManager manager = clipboardManager();
                ClipData clipboard = manager == null ? null : manager.getPrimaryClip();
                if (clipboard == null || clipboard.getItemCount() == 0
                        || !TextUtils.equals(text, clipboard.getItemAt(0).getText())) {
                    Log.i(TAG, "history paste: clipboard changed");
                    showHistoryPasteFailure();
                    return;
                }
                invalidateLearning();
                boolean sent = connection.performContextMenuAction(android.R.id.paste);
                Log.i(TAG, "history paste: native request accepted=" + sent);
                if (!sent) {
                    showHistoryPasteFailure();
                    return;
                }
                mEnterSpaceBeforeCommitting = false;
                clearSuggestionsDelayed();
                requestPreviewRefresh();
            } catch (RuntimeException ignored) {
                Log.i(TAG, "history paste: native request failed");
                showHistoryPasteFailure();
            }
        }, 150);
        return true;
    }

    private void showHistoryPasteFailure() {
        android.widget.Toast.makeText(this, R.string.clipboard_paste_failed, android.widget.Toast.LENGTH_LONG).show();
    }

    long editorGeneration() { return mEditorGeneration; }

    boolean canDictate() {
        EditorInfo info = getCurrentInputEditorInfo();
        return isClipboardHistoryAllowed() && info != null
                && (info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT;
    }

    boolean insertDictationText(long editorGeneration, String text) {
        invalidateLearning();
        if (editorGeneration != mEditorGeneration || !canDictate() || text == null || text.trim().isEmpty()) return false;
        InputConnection connection = getCurrentInputConnection();
        try {
            if (connection == null || !connection.commitText(text, 1)) return false;
            mEnterSpaceBeforeCommitting = false;
            clearSuggestionsDelayed();
            requestPreviewRefresh();
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    ClipboardHistory clipboardHistory() {
        if (mClipboardHistory == null) mClipboardHistory = ClipboardHistory.get(this);
        return mClipboardHistory;
    }

    private void handleTextEntry(final int type, final int keyCode, final CharSequence text) {
        final InputConnection connection = getCurrentInputConnection();
        if (connection != null) {
            boolean updateSuggestions;
            if (type != InputListener.ENTRY_TYPE_STRING && type != InputListener.ENTRY_TYPE_SUGGESTION && type != InputListener.ENTRY_TYPE_ACTION) invalidateLearning();
            switch (type) {
                case InputListener.ENTRY_TYPE_STRING:
                    clearSuggestionsDelayed();
                    if (mEnterSpaceBeforeCommitting && mKeyboardController.enableAutoEnterSpace()) {
                        if (LeanbackUtils.isAlphabet(keyCode)) {
                            invalidateLearning();
                            connection.commitText(" ", 1);
                        }

                        mEnterSpaceBeforeCommitting = false;
                    }

                    commitTypedKey(connection,keyCode,text);
                    updateSuggestions = true;
                    if (keyCode == LeanbackKeyboardView.ASCII_PERIOD) {
                        mEnterSpaceBeforeCommitting = true;
                    }
                    break;
                case InputListener.ENTRY_TYPE_BACKSPACE_LINE:
                    clearSuggestionsDelayed();
                    deleteCurrentLine(connection);
                    mEnterSpaceBeforeCommitting = false;
                    updateSuggestions = true;
                    break;
                case InputListener.ENTRY_TYPE_BACKSPACE_WORD:
                    clearSuggestionsDelayed();
                    deletePreviousWord(connection);
                    mEnterSpaceBeforeCommitting = false;
                    updateSuggestions = true;
                    break;
                case InputListener.ENTRY_TYPE_BACKSPACE:
                    clearSuggestionsDelayed();
                    connection.deleteSurroundingText(1, 0);
                    mEnterSpaceBeforeCommitting = false;
                    updateSuggestions = true;
                    break;
                case InputListener.ENTRY_TYPE_VOICE:
                    updateSuggestions = insertDictationText(mEditorGeneration, text == null ? null : text.toString());
                    break;
                case InputListener.ENTRY_TYPE_SUGGESTION:
                    // Only actual selectable completions may enter this path, not the passive preview.
                    EditorInfo current = getCurrentInputEditorInfo();
                    if (text == null || !mKeyboardController.areSuggestionsEnabled() || current == null ||
                            !EditorPreviewPolicy.allowsSuggestions(current.inputType, current.imeOptions,
                                    current.fieldName, current.hintText, current.label)) return;
                    clearSuggestionsDelayed();
                    if (mSuggestionsFactory.isLearnedRow(keyCode, text)) {
                        selectLearned(connection, text);
                        mEnterSpaceBeforeCommitting = false;
                        updateSuggestions = true;
                        break;
                    }
                    invalidateLearning();
                    if (!mSuggestionsFactory.shouldSuggestionsAmend()) {
                        connection.deleteSurroundingText(LeanbackUtils.getCharLengthBeforeCursor(connection), LeanbackUtils.getCharLengthAfterCursor(connection));
                    } else {
                        int location = LeanbackUtils.getAmpersandLocation(connection);
                        connection.setSelection(location, location);
                        connection.deleteSurroundingText(0, LeanbackUtils.getCharLengthAfterCursor(connection));
                    }

                    connection.commitText(text, 1);
                    mEnterSpaceBeforeCommitting = true;
                case InputListener.ENTRY_TYPE_ACTION:  // User presses Go, Send, Search etc
                    String completed = type == InputListener.ENTRY_TYPE_ACTION ? completedLearningWord(connection) : null;
                    boolean result = sendDefaultEditorAction(true);
                    if (result && completed != null && mLocalWordStore != null) mLocalWordStore.record(completed);

                    if (result) {
                        hideWindow(); // SmartYouTubeTV: hide kbd on search page fix
                    } else {
                        LeanbackUtils.sendEnterKey(connection);
                    }

                    updateSuggestions = false;
                    break;
                case InputListener.ENTRY_TYPE_LEFT:
                case InputListener.ENTRY_TYPE_RIGHT:
                    BidiFormatter formatter = BidiFormatter.getInstance();

                    CharSequence textBeforeCursor = connection.getTextBeforeCursor(1000, 0);
                    int lenBefore = 0;
                    boolean isRtlBefore = false;
                    //int rtlLenBefore = 0;
                    if (textBeforeCursor != null) {
                        lenBefore = textBeforeCursor.length();
                        isRtlBefore = formatter.isRtl(textBeforeCursor);
                        //rtlLenBefore = LeanbackUtils.getRtlLenBeforeCursor(textBeforeCursor);
                    }

                    CharSequence textAfterCursor = connection.getTextAfterCursor(1000, 0);
                    int lenAfter = 0;
                    //int rtlLenAfter = 0;
                    boolean isRtlAfter = false;
                    if (textAfterCursor != null) {
                        lenAfter = textAfterCursor.length();
                        isRtlAfter = formatter.isRtl(textAfterCursor);
                        //rtlLenAfter = LeanbackUtils.getRtlLenAfterCursor(textAfterCursor);
                    }

                    int index = lenBefore;
                    if (type == InputListener.ENTRY_TYPE_LEFT) {
                        if (lenBefore > 0) {
                            if (!isRtlBefore) {
                                index = lenBefore - 1;
                            } else {
                                if (lenAfter == 0) {
                                    index = 1;
                                } else if (lenAfter == 1) {
                                    index = 0;
                                } else {
                                    index = lenBefore + 1;
                                }
                            }
                        }

                        //Log.d(TAG, String.format("direction key: before: lenBefore=%s, lenAfter=%s, rtlLenBefore=%s, rtlLenAfter=%s", lenBefore, lenAfter, rtlLenBefore, rtlLenAfter));
                        Log.d(TAG, String.format("direction key: before: lenBefore=%s, lenAfter=%s, isRtlBefore=%s", lenBefore, lenAfter, isRtlBefore));
                    } else {
                        if (lenAfter > 0) {
                            if (!isRtlAfter) {
                                index = lenBefore + 1;
                            } else {
                                if (lenBefore == 0) {
                                    index = lenAfter - 1;
                                } else if (lenBefore == 1) {
                                    index = lenAfter + 1;
                                } else {
                                    index = lenBefore - 1;
                                }
                            }
                        }

                        //Log.d(TAG, String.format("direction key: after: lenBefore=%s, lenAfter=%s, rtlLenBefore=%s, rtlLenAfter=%s", lenBefore, lenAfter, rtlLenBefore, rtlLenAfter));
                        Log.d(TAG, String.format("direction key: after: lenBefore=%s, lenAfter=%s, isRtlAfter=%s", lenBefore, lenAfter, isRtlAfter));
                    }

                    Log.d(TAG, "direction key: index: " + index);

                    connection.setSelection(index, index);
                    updateSuggestions = true;
                    break;
                case InputListener.ENTRY_TYPE_DISMISS:
                    connection.performEditorAction(EditorInfo.IME_ACTION_NONE);
                    updateSuggestions = false;
                    break;
                case InputListener.ENTRY_TYPE_VOICE_DISMISS:
                    connection.performEditorAction(EditorInfo.IME_ACTION_GO);
                    updateSuggestions = false;
                    break;
                default:
                    updateSuggestions = true;
            }

            if (updateSuggestions && mRelayViewActive) {
                requestPreviewRefresh();
                if (mKeyboardController.areSuggestionsEnabled()) {
                    refreshSuggestionRows();
                }
            }
        }
    }

    @Override
    public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart, int newSelEnd,
                                  int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd);
        mLearningSelectionStart = newSelStart;
        mLearningSelectionEnd = newSelEnd;
        if (newSelStart != newSelEnd || newSelStart < oldSelStart || newSelStart > oldSelStart + 2) invalidateLearning();
        requestPreviewRefresh();
    }

    @Override
    public View onCreateInputView() {
        mInputView = mKeyboardController.getView();
        mInputView.requestFocus();

        return mInputView;
    }

    @Override
    public void onDisplayCompletions(CompletionInfo[] infos) {
        EditorInfo info = getCurrentInputEditorInfo();
        if (mRelayViewActive && mKeyboardController.areSuggestionsEnabled() && info != null &&
                EditorPreviewPolicy.allowsSuggestions(info.inputType, info.imeOptions,
                        info.fieldName, info.hintText, info.label)) {
            mShouldClearSuggestions = false;
            mHandler.removeMessages(123);
            mSuggestionsFactory.onDisplayCompletions(infos);
            refreshSuggestionRows();
        }

    }

    @Override
    public boolean onEvaluateFullscreenMode() {
        return false; // don't change it (true shows edit dialog above kbd)
    }

    /**
     * At this point, decision whether to show kbd taking place<br/>
     * <a href="https://stackoverflow.com/questions/7449283/is-it-possible-to-have-both-physical-keyboard-and-soft-keyboard-active-at-the-sa">More info</a>
     * @return whether to show kbd
     */
    @Override
    public boolean onEvaluateInputViewShown() {
        Log.d(TAG, "onEvaluateInputViewShown");
        return mForceShowKbd || super.onEvaluateInputViewShown();
    }

    // FireTV fix
    @Override
    public boolean onShowInputRequested(int flags, boolean configChange) {
        Log.d(TAG, "onShowInputRequested");
        return mForceShowKbd || super.onShowInputRequested(flags, configChange);
    }

    @Override
    public void onFinishInputView(boolean finishingInput) {
        resetLearning();
        if (mKeyboardController != null && mKeyboardController.isClipboardPanelOpen()) Log.i(TAG, "clipboard history finishInputView finishing=" + finishingInput);
        mRelayViewActive = false;
        mHandler.removeCallbacks(previewRefresh);
        stopRelay();
        ++mEditorGeneration;
        if (mKeyboardController != null) mKeyboardController.closeDictation();
        if (mKeyboardController != null) mKeyboardController.closeClipboardPanel();
        super.onFinishInputView(finishingInput);
        sendBroadcast(new Intent(IME_CLOSE));
        mSuggestionsFactory.clearSuggestions();

        // Retain the prepared layout; reset transient state without reparsing XML.
        mHandler.removeMessages(MSG_SUGGESTIONS_CLEAR);
        if (mKeyboardController != null) mKeyboardController.prepareForHide();
    }

    @SuppressLint("NewApi")
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return isInputViewShown() &&
                (event.getSource() & InputDevice.SOURCE_TOUCH_NAVIGATION) == InputDevice.SOURCE_TOUCH_NAVIGATION &&
                mKeyboardController.onGenericMotionEvent(event) || super.onGenericMotionEvent(event);
    }

    @SuppressLint("WrongConstant")
    public void hideIme() {
        requestHideSelf(InputMethodService.BACK_DISPOSITION_DEFAULT);
    }

    @Override
    public void onInitializeInterface() {
        long started = System.nanoTime();
        if (mKeyboardController != null) {
            mKeyboardController.closeDictation();
            mKeyboardController.closeClipboardPanel();
        }
        mKeyboardController = new LeanbackKeyboardController(this, mInputListener);
        mKeyboardController.setHideWhenPhysicalKeyboardUsed(!mForceShowKbd);
        mEnterSpaceBeforeCommitting = false;
        mSuggestionsFactory = new LeanbackSuggestionsFactory(this, MAX_SUGGESTIONS);
        logPerformance("initialize", started);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        //// DOESN'T WORK!!!
        //// Hide keyboard on ESC key: https://github.com/yuliskov/SmartYouTubeTV/issues/142
        //event = mapEscToBack(event);
        //keyCode = mapEscToBack(keyCode);

        // Hide keyboard on ESC key: https://github.com/yuliskov/SmartYouTubeTV/issues/142
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && !mKeyboardController.isClipboardPanelOpen() && !mKeyboardController.isDictationOpen() && !mKeyboardController.isSelectionOpen()) {
            hideIme();
            return true;
        }

        return isInputViewShown() && mKeyboardController.onKeyDown(keyCode, event) || super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        //// DOESN'T WORK!!!
        //// Hide keyboard on ESC key: https://github.com/yuliskov/SmartYouTubeTV/issues/142
        //event = mapEscToBack(event);
        //keyCode = mapEscToBack(keyCode);

        return isInputViewShown() && mKeyboardController.onKeyUp(keyCode, event) || super.onKeyUp(keyCode, event);
    }

    private KeyEvent mapEscToBack(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_ESCAPE) {
            // pay attention, you must pass the same action
            event = new KeyEvent(event.getAction(), KeyEvent.KEYCODE_BACK);
        }
        return event;
    }

    private int mapEscToBack(int keyCode) {
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
            keyCode = KeyEvent.KEYCODE_BACK;
        }
        return keyCode;
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        if (intent != null) {
            Log.d(TAG, "onStartCommand: " + intent.toUri(0));

            if (intent.getBooleanExtra(COMMAND_RESTART, false)) {
                Log.d(TAG, "onStartCommand: trying to restart service");

                reInitKeyboard();

                return Service.START_REDELIVER_INTENT;
            }
        }

        return super.onStartCommand(intent, flags, startId);
    }

    @Override
    public void onStartInput(EditorInfo info, boolean restarting) {
        resetLearning();
        mLearningSelectionStart = info == null ? -1 : info.initialSelStart;
        mLearningSelectionEnd = info == null ? -1 : info.initialSelEnd;
        if (mKeyboardController != null && mKeyboardController.isClipboardPanelOpen()) Log.i(TAG, "clipboard history startInput restarting=" + restarting);
        mRelayViewActive = false;
        mHandler.removeCallbacks(previewRefresh);
        stopRelay();
        ++mEditorGeneration;
        if (mKeyboardController != null) mKeyboardController.closeDictation();
        if (mKeyboardController != null) mKeyboardController.closeClipboardPanel();
        super.onStartInput(info, restarting);
        mHandler.removeMessages(MSG_SUGGESTIONS_CLEAR);
        mEnterSpaceBeforeCommitting = false;
        mSuggestionsFactory.onStartInput(info);
        mKeyboardController.onStartInput(info);
    }

    @Override
    public void onStartInputView(EditorInfo info, boolean restarting) {
        resetLearning();
        if (mKeyboardController != null && mKeyboardController.isClipboardPanelOpen()) Log.i(TAG, "clipboard history startInputView restarting=" + restarting);
        long started = System.nanoTime();
        super.onStartInputView(info, restarting);
        mRelayViewActive = true;
        ClipboardRelayService.ensureStarted(this, false);
        ensureRelay(false);

        mKeyboardController.onStartInputView();
        mKeyboardController.refreshInputPreview();
        sendBroadcast(new Intent(IME_OPEN));
        if (mKeyboardController.areSuggestionsEnabled()) {
            mSuggestionsFactory.createSuggestions();
            refreshSuggestionRows();

            // NOTE: FileManager+ rename item fix: https://t.me/LeanKeyboard/931
            // NOTE: Code below deletes text that has selection.
            //InputConnection connection = getCurrentInputConnection();
            //if (connection != null) {
            //    String text = LeanbackUtils.getEditorText(connection);
            //    connection.deleteSurroundingText(LeanbackUtils.getCharLengthBeforeCursor(connection), LeanbackUtils.getCharLengthAfterCursor(connection));
            //    connection.commitText(text, 1);
            //}
        }
        logPerformance("show_prepare", started);
        final long generation = mEditorGeneration;
        final View view = mInputView;
        if (view != null) {
            final android.view.ViewTreeObserver observer = view.getViewTreeObserver();
            if (observer.isAlive()) observer.addOnDrawListener(new android.view.ViewTreeObserver.OnDrawListener() {
                private boolean reported;
                @Override public void onDraw() {
                    if (reported) return;
                    reported = true;
                    if (generation == mEditorGeneration && isInputViewShown()) logPerformance("show_first_draw", started);
                    view.post(() -> {
                        android.view.ViewTreeObserver current = view.getViewTreeObserver();
                        if (observer.isAlive()) observer.removeOnDrawListener(this);
                        else if (current.isAlive()) current.removeOnDrawListener(this);
                    });
                }
            });
        }
    }

    private void logPerformance(String stage, long started) {
        Runtime runtime = Runtime.getRuntime();
        Log.i("MLeanPerf", stage + " elapsed_us=" + ((System.nanoTime() - started) / 1000)
                + " java_heap_kib=" + ((runtime.totalMemory() - runtime.freeMemory()) / 1024));
    }

    @Override
    public void onFinishInput() {
        resetLearning();
        mRelayViewActive = false;
        mHandler.removeCallbacks(previewRefresh);
        stopRelay();
        ++mEditorGeneration;
        if (mKeyboardController != null) {
            mKeyboardController.clearInputPreview();
            mKeyboardController.closeDictation();
        }
        super.onFinishInput();
    }

    @Override
    public void onDestroy() {
        resetLearning();
        mRelayViewActive = false;
        mHandler.removeCallbacks(previewRefresh);
        stopRelay();
        ++mEditorGeneration;
        if (mKeyboardController != null) {
            mKeyboardController.clearInputPreview();
            mKeyboardController.closeDictation();
        }
        super.onDestroy();
    }

    private void reInitKeyboard() {
        resetLearning();
        initSettings();

        if (mKeyboardController != null) {
            mKeyboardController.initKeyboards();
        }
    }
}
