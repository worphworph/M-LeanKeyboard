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
    private TypedLearningCommit mPendingLearningCommit;
    // Editor epoch differs from relay/view generation: hiding the IME is not a focus change.
    private long mHardwareEditorEpoch;
    private HardwareLearningCommit mHardwareLearningCommit;
    private final Runnable confirmHardwareLearning=this::confirmHardwareLearningNow;

    private static final class HardwareLearningCommit {
        final long epoch;
        final InputConnection connection;
        final LearningCommitEvidence evidence;
        final RemoteLearningCandidate remote;
        final String ownWord;
        final int mode,context;
        final LearningDiagnostics.Path path;
        int attempts;
        HardwareLearningCommit(long epoch,InputConnection connection,LearningCommitEvidence evidence,
                               RemoteLearningCandidate remote,String ownWord,int mode,int context,LearningDiagnostics.Path path) {
            this.epoch=epoch;this.connection=connection;this.evidence=evidence;this.remote=remote;this.ownWord=ownWord;
            this.mode=mode;this.context=context;this.path=path;
        }
    }

    private void cancelHardwareLearning() {
        mHandler.removeCallbacks(confirmHardwareLearning);
        mHardwareLearningCommit=null;
    }

    private void prepareHardwareLearning(String delimiter,LearningDiagnostics.Path path) {
        finishHardwareLearning(true);
        if(!learningAllowed() || !isInputViewShown() || mKeyboardController==null
                || mKeyboardController.isClipboardPanelOpen() || mKeyboardController.isDictationOpen() || mKeyboardController.isSelectionOpen()) return;
        InputConnection c=getCurrentInputConnection();
        if(c==null)return;
        int mode=currentLearningMode(),context=currentLearningContext();
        try {
            RemoteLearningCandidate remote=takeRemoteLearningCandidate(c);
            String ownWord=remote==null?completedLearningWord(c):null;
            if(remote==null && ownWord==null){
                learningDiagnostic(LearningDiagnostics.Event.CANDIDATE_UNAVAILABLE,path,mode,context);
                return;
            }
            CharSequence before=c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0);
            CharSequence after=c.getTextAfterCursor(1,0);
            boolean selected=selection(c);
            if(remote!=null && !remote.matches(mode,before,after,selected)) {
                learningDiagnostic(LearningDiagnostics.Event.CANDIDATE_MISMATCH,path,mode,context);
                return;
            }
            LearningCommitEvidence evidence=LearningCommitEvidence.capture(delimiter,before,after,selected,LocalWordLearning.MAX_CHARS+1);
            if(evidence==null)return;
            mHardwareLearningCommit=new HardwareLearningCommit(mHardwareEditorEpoch,c,evidence,remote,ownWord,mode,context,path);
            learningDiagnostic(LearningDiagnostics.Event.ACTION_REQUESTED,path,mode,context);
            // Do not send or consume the key. Android/app will handle it in the existing path.
            mHandler.postDelayed(confirmHardwareLearning,24);
        } catch(RuntimeException ignored){cancelHardwareLearning();}
    }

    private void confirmHardwareLearningNow() {
        if(finishHardwareLearning(false)) return;
        HardwareLearningCommit task=mHardwareLearningCommit;
        if(task!=null && ++task.attempts<4) mHandler.postDelayed(confirmHardwareLearning,40);
        else finishHardwareLearning(true);
    }

    private boolean finishHardwareLearning(boolean finalCheck) {
        HardwareLearningCommit task=mHardwareLearningCommit;
        if(task==null)return true;
        try {
            InputConnection c=getCurrentInputConnection();
            boolean same=c!=null && task.connection==c && task.epoch==mHardwareEditorEpoch
                    && task.mode==currentLearningMode() && task.context==currentLearningContext();
            // A controller-driven keyboard hide must not erase this single already-staged proof.
            // Current editor policy and epoch must still match; actual field changes cancel below.
            if(!same || !currentEditorLearningAllowed()){
                cancelHardwareLearning();
                learningDiagnostic(LearningDiagnostics.Event.CANDIDATE_CANCELLED,task.path,task.mode,task.context);
                return true;
            }
            int verdict=HardwareLearningProof.verify(task.evidence,same,true,
                    c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),c.getTextAfterCursor(1,0),selection(c));
            if(verdict==LearningCommitEvidence.CONFIRMED) {
                cancelHardwareLearning();
                learningDiagnostic(LearningDiagnostics.Event.CANDIDATE_VERIFIED,task.path,task.mode,task.context);
                if(task.remote!=null) recordRemoteCandidate(task.remote,task.path);
                else diagnosticSave(mLocalWordStore!=null && mLocalWordStore.record(task.mode,task.context,task.ownWord),
                        task.path,task.mode,task.context);
                if(mLocalWordStore!=null)mLocalWordStore.dictionary.reset();
                return true;
            }
            if(verdict!=LearningCommitEvidence.STALE || finalCheck) {
                cancelHardwareLearning();
                learningDiagnostic(verdict==LearningCommitEvidence.STALE?LearningDiagnostics.Event.CANDIDATE_TIMEOUT:
                        LearningDiagnostics.Event.CANDIDATE_MISMATCH,task.path,task.mode,task.context);
                return true;
            }
            return false;
        } catch(RuntimeException ignored){
            cancelHardwareLearning();return true;
        }
    }

    private static boolean freshUnmodifiedHardwareKey(KeyEvent event) {
        return event!=null && event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0
                && event.hasNoModifiers() && !event.isCanceled();
    }
    private RemoteLearningCandidate mRemoteLearningCandidate;
    private long mRemoteLearningGeneration=-1;
    private final LearningDiagnostics learningDiagnostics=new LearningDiagnostics();
    private void learningDiagnostic(LearningDiagnostics.Event event,LearningDiagnostics.Path path,int mode,int context){
        try {
            String line=learningDiagnostics.message(android.os.SystemClock.elapsedRealtime(),event,path,mode,context);
            if(line!=null)Log.i("MLeanLearning",line);
        } catch(RuntimeException ignored) {} // diagnostics must never alter editor behavior
    }
    private LearningDiagnostics.Path currentDiagnosticAction(){
        EditorInfo info=getCurrentInputEditorInfo();
        return LearningDiagnostics.editorAction(info==null?0:info.imeOptions);
    }
    private static LearningDiagnostics.Path commitPath(TypedLearningCommit task){
        if(task.remote!=null)return task.confirmRemote?LearningDiagnostics.Path.SPACE:LearningDiagnostics.Path.REMOTE;
        if(task.evidence.domainPrior!=null)return LearningDiagnostics.Path.DOMAIN;
        String key=task.evidence.key;
        return key!=null&&key.codePointCount(0,key.length())==1&&Character.isWhitespace(key.codePointAt(0))
                ?LearningDiagnostics.Path.SPACE:LearningDiagnostics.Path.KEY;
    }
    private void diagnosticTask(LearningDiagnostics.Event event,TypedLearningCommit task){
        learningDiagnostic(event,commitPath(task),task.mode,task.context);
    }
    private void diagnosticSave(boolean queued,LearningDiagnostics.Path path,int mode,int context){
        learningDiagnostic(queued?LearningDiagnostics.Event.SAVE_QUEUED:LearningDiagnostics.Event.SAVE_SKIPPED,path,mode,context);
    }
    private final Runnable confirmLearningCommit = this::confirmLearningCommitNow;
    private void confirmLearningCommitNow() {
        if (mPendingLearningCommit==null) return;
        if (resolveLearningCommit(false)) {
            if (mRelayViewActive && mKeyboardController.areSuggestionsEnabled()) refreshSuggestionRows();
        } else {
            mPendingLearningCommit.attempts++;
            if (mPendingLearningCommit.attempts < 4) mHandler.postDelayed(confirmLearningCommit, 40);
            else {
                diagnosticTask(LearningDiagnostics.Event.CANDIDATE_TIMEOUT,mPendingLearningCommit);
                invalidateLearning();
            }
        }
    }

    private static final class TypedLearningCommit {
        final long generation;
        final LearningCommitEvidence evidence;
        final RemoteLearningCandidate remote;
        final boolean confirmRemote;
        final int mode, context;
        int attempts;
        TypedLearningCommit(long generation, LearningCommitEvidence evidence,int mode,int context) {
            this(generation,evidence,null,false,mode,context);
        }
        TypedLearningCommit(long generation, LearningCommitEvidence evidence,RemoteLearningCandidate remote,boolean confirmRemote,int mode,int context) {
            this.generation=generation; this.evidence=evidence;this.remote=remote;this.confirmRemote=confirmRemote;
            this.mode=mode;this.context=context;
        }
    }

    private void cancelLearningCommit() {
        mHandler.removeCallbacks(confirmLearningCommit);
        mPendingLearningCommit=null;
    }

    /** Never infer the typed token from editor text; use it only to verify our own key. */
    private boolean resolveLearningCommit(boolean finalCheck) {
        TypedLearningCommit task=mPendingLearningCommit;
        if (task==null) return true;
        if (task.generation!=mEditorGeneration || !learningAllowed() ||
                task.mode!=currentLearningMode() || task.context!=currentLearningContext()) {
            diagnosticTask(LearningDiagnostics.Event.CANDIDATE_CANCELLED,task);
            invalidateLearning(); return true;
        }
        try {
            InputConnection c=getCurrentInputConnection();
            if(c==null) { diagnosticTask(LearningDiagnostics.Event.CANDIDATE_UNAVAILABLE,task);invalidateLearning();return true; }
            CharSequence actual=c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0);
            int verdict=task.evidence.verify(actual);
            if(verdict==LearningCommitEvidence.CONFIRMED) {
                CharSequence after=c.getTextAfterCursor(1,0);
                if (selection(c) || after==null || !task.evidence.after.equals(after.toString())) {
                    diagnosticTask(LearningDiagnostics.Event.CANDIDATE_MISMATCH,task);
                    invalidateLearning();return true;
                }
                cancelLearningCommit();
                LocalWordStore store=words();
                if(commitPath(task)!=LearningDiagnostics.Path.KEY)
                    diagnosticTask(LearningDiagnostics.Event.CANDIDATE_VERIFIED,task);
                if(task.remote!=null) {
                    if(task.confirmRemote) recordRemoteCandidate(task.remote,LearningDiagnostics.Path.SPACE);
                    else {
                        mRemoteLearningCandidate=task.remote;
                        mRemoteLearningGeneration=task.generation;
                    }
                } else if(task.evidence.domainPrior!=null) {
                    if(!store.dictionary.completeEmail(task.evidence.domainPrior,task.evidence.expected)){
                        diagnosticTask(LearningDiagnostics.Event.CANDIDATE_MISMATCH,task);invalidateLearning();
                    }
                } else {
                    boolean queued=store.record(task.mode,task.context,store.dictionary.acceptedKey(task.evidence.key,
                            task.evidence.before,task.evidence.after,task.evidence.selected));
                    if(commitPath(task)==LearningDiagnostics.Path.SPACE)
                        diagnosticSave(queued,LearningDiagnostics.Path.SPACE,task.mode,task.context);
                }
                return true;
            }
            if(verdict==LearningCommitEvidence.CONFLICT || finalCheck) {
                diagnosticTask(verdict==LearningCommitEvidence.CONFLICT?LearningDiagnostics.Event.CANDIDATE_MISMATCH:
                        LearningDiagnostics.Event.CANDIDATE_TIMEOUT,task);
                invalidateLearning();return true;
            }
            return false; // an asynchronous editor has not applied the key yet
        } catch(RuntimeException ignored) {
            diagnosticTask(LearningDiagnostics.Event.CANDIDATE_UNAVAILABLE,task);
            invalidateLearning();return true;
        }
    }

    private boolean learningAllowed() {
        return mRelayViewActive && currentEditorLearningAllowed();
    }

    private boolean currentEditorLearningAllowed() {
        EditorInfo info = getCurrentInputEditorInfo();
        LeanKeyPreferences prefs = LeanKeyPreferences.instance(this);
        return prefs.getLocalLearningEnabled() && prefs.getSuggestionsEnabled()
                && info != null && LocalWordLearning.eligible(info.inputType, info.imeOptions, info.fieldName, info.hintText, info.label, info.privateImeOptions);
    }

    private int currentLearningMode(){
        EditorInfo info=getCurrentInputEditorInfo();
        return info==null ? LocalWordLearning.WORD : LocalWordLearning.modeFor(info.inputType);
    }
    private int currentLearningContext(){
        EditorInfo info=getCurrentInputEditorInfo();
        return info==null ? DictionaryWordContext.UNKNOWN : DictionaryWordContext.classify(info.inputType,info.imeOptions);
    }
    private LocalWordStore words() {
        if (mLocalWordStore == null) mLocalWordStore = LocalWordStore.get(this);
        EditorInfo info=getCurrentInputEditorInfo();
        if(info!=null){
            mLocalWordStore.dictionary.setMode(LocalWordLearning.modeFor(info.inputType));
            mLocalWordStore.dictionary.setContext(DictionaryWordContext.classify(info.inputType,info.imeOptions));
        }
        return mLocalWordStore;
    }

    private void resetLearning() {
        cancelLearningCommit();
        clearRemoteLearningCandidate();
        if (mLocalWordStore != null) mLocalWordStore.dictionary.reset();
    }
    private void invalidateLearning() {
        cancelHardwareLearning();
        cancelLearningCommit();
        clearRemoteLearningCandidate();
        if (mLocalWordStore != null) mLocalWordStore.dictionary.invalidate();
    }
    private void clearRemoteLearningCandidate() {
        mRemoteLearningCandidate=null;
        mRemoteLearningGeneration=-1;
    }
    /** Consume only verified content from the authenticated editor relay, never from an arbitrary editor read. */
    private RemoteLearningCandidate takeRemoteLearningCandidate(InputConnection c) {
        resolveLearningCommit(true);
        RemoteLearningCandidate candidate=mRemoteLearningCandidate;
        long generation=mRemoteLearningGeneration;
        clearRemoteLearningCandidate();
        if(candidate==null)return null;
        if(generation!=mEditorGeneration || !learningAllowed()){
            learningDiagnostic(LearningDiagnostics.Event.CANDIDATE_CANCELLED,LearningDiagnostics.Path.REMOTE,candidate.mode,candidate.context);
            return null;
        }
        try {
            EditorInfo info=getCurrentInputEditorInfo();
            boolean matches=info!=null && candidate.context==currentLearningContext() && candidate.matches(LocalWordLearning.modeFor(info.inputType),
                    c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),
                    c.getTextAfterCursor(1,0),selection(c));
            if(!matches)learningDiagnostic(LearningDiagnostics.Event.CANDIDATE_MISMATCH,LearningDiagnostics.Path.REMOTE,candidate.mode,candidate.context);
            return matches?candidate:null;
        } catch(RuntimeException ignored) {
            learningDiagnostic(LearningDiagnostics.Event.CANDIDATE_UNAVAILABLE,LearningDiagnostics.Path.REMOTE,candidate.mode,candidate.context);
            return null;
        }
    }
    private void recordRemoteCandidate(RemoteLearningCandidate candidate,LearningDiagnostics.Path path) {
        if(candidate==null || mLocalWordStore==null)return;
        // Record with the original verified category even if the action changes focus.
        diagnosticSave(mLocalWordStore.recordVerifiedRemote(candidate.mode,candidate.context,candidate.words),
                path,candidate.mode,candidate.context);
    }
    private boolean selection(InputConnection c) {
        CharSequence selected = c.getSelectedText(0);
        return (selected != null && selected.length() > 0)
                || (mLearningSelectionStart >= 0 && mLearningSelectionEnd >= 0 && mLearningSelectionStart != mLearningSelectionEnd);
    }
    private void commitTypedKey(InputConnection c, int keyCode, CharSequence text) {
        // Resolve the previous key before capturing evidence for the next.
        resolveLearningCommit(true);
        RemoteLearningCandidate remote = null;
        if (keyCode==LeanbackKeyboardView.ASCII_SPACE && " ".contentEquals(text==null?"":text)) remote=takeRemoteLearningCandidate(c);
        else clearRemoteLearningCandidate();
        boolean eligible = learningAllowed() && keyCode != LeanbackKeyboardView.NOT_A_KEY && text != null
                && text.toString().codePointCount(0, text.length()) == 1;
        LearningCommitEvidence evidence = null;
        if (eligible) {
            try {
                CharSequence before=c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0);
                CharSequence after=c.getTextAfterCursor(1,0);
                boolean selected=selection(c);
                if(remote!=null && !remote.matches(currentLearningMode(),before,after,selected)) {
                    learningDiagnostic(LearningDiagnostics.Event.CANDIDATE_MISMATCH,LearningDiagnostics.Path.SPACE,remote.mode,remote.context);
                    remote=null;
                }
                evidence=LearningCommitEvidence.capture(text.toString(),before,after,selected,LocalWordLearning.MAX_CHARS+1);
            } catch(RuntimeException ignored) {}
        }
        int mode=currentLearningMode(), context=currentLearningContext();
        boolean accepted = c.commitText(text, 1);
        if (evidence==null || !accepted) {
            if(eligible&&(keyCode==LeanbackKeyboardView.ASCII_SPACE||!accepted))
                learningDiagnostic(accepted?LearningDiagnostics.Event.CANDIDATE_UNAVAILABLE:LearningDiagnostics.Event.COMMIT_REJECTED,
                        keyCode==LeanbackKeyboardView.ASCII_SPACE?LearningDiagnostics.Path.SPACE:LearningDiagnostics.Path.KEY,mode,context);
            invalidateLearning(); return;
        }
        mPendingLearningCommit=new TypedLearningCommit(mEditorGeneration,evidence,remote,remote!=null,mode,context);
        if (!resolveLearningCommit(false)) mHandler.postDelayed(confirmLearningCommit,24);
    }
    private String completedLearningWord(InputConnection c) {
        resolveLearningCommit(true);
        if (!learningAllowed() || mLocalWordStore == null) { resetLearning(); return null; }
        try {
            return words().dictionary.explicitCommit(c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),
                    c.getTextAfterCursor(1,0),selection(c));
        } catch(RuntimeException ignored) { invalidateLearning(); return null; }
    }
    private void refreshSuggestionRows() {
        resolveLearningCommit(false);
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
    /** Built-in email suffix: remain in the same editor; do not submit it. */
    private void selectEmailDomain(InputConnection c, CharSequence domain) {
        resolveLearningCommit(true);
        EditorInfo info=getCurrentInputEditorInfo();
        if(info==null || LocalWordLearning.modeFor(info.inputType)!=LocalWordLearning.EMAIL) return;
        try {
            EmailDomainCompletion edit=EmailDomainCompletion.plan(
                    c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),
                    c.getTextAfterCursor(LocalWordLearning.MAX_CHARS+1,0),domain,selection(c));
            if(edit==null || edit.completed.equals(edit.before+edit.after)) return;
            LearningCommitEvidence evidence=null;
            if(learningAllowed() && mLocalWordStore!=null && edit.after.isEmpty()
                    && words().dictionary.canCompleteEmail(edit.before)) evidence=LearningCommitEvidence.domain(edit);
            if(evidence!=null) mPendingLearningCommit=new TypedLearningCommit(mEditorGeneration,evidence,LocalWordLearning.EMAIL,DictionaryWordContext.UNKNOWN);
            else invalidateLearning();
            c.beginBatchEdit();
            boolean accepted;
            try {
                boolean deleted=(edit.deleteBefore==0 && edit.deleteAfter==0)
                        || c.deleteSurroundingText(edit.deleteBefore,edit.deleteAfter);
                accepted=deleted && c.commitText(edit.suffix,1);
            } finally { c.endBatchEdit(); }
            if(!accepted) invalidateLearning();
            else if(evidence!=null && !resolveLearningCommit(false)) mHandler.postDelayed(confirmLearningCommit,24);
        } catch(RuntimeException ignored) { invalidateLearning(); }
    }
    private void selectLearned(InputConnection c, CharSequence suggestion) {
        if (!learningAllowed() || mLocalWordStore == null) return;
        LocalWordLearning d = words().dictionary;
        try {
            String prefix = d.prefix();
            if (prefix.isEmpty() || !d.suggestions(prefix,4).contains(suggestion.toString())
                    || !d.matches(c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),c.getTextAfterCursor(1,0),selection(c))) return;
            int mode=currentLearningMode(),context=currentLearningContext();
            c.beginBatchEdit();
            try {
                String value=suggestion.toString();
                boolean accepted;
                if (value.startsWith(prefix)) accepted=c.commitText(value.substring(prefix.length()),1);
                else accepted=c.deleteSurroundingText(prefix.length(),0) && c.commitText(suggestion,1);
                if (accepted) diagnosticSave(mLocalWordStore.record(mode,context,value),LearningDiagnostics.Path.SUGGESTION,mode,context);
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
        ClipboardHistoryObserver.attachIme(this);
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
    private InputConnection selectionConnection;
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
        selectionConnection=getCurrentInputConnection();
        if(selectionConnection==null)return false;
        selectionGeneration = mEditorGeneration;
        selectionAnchor = selectionOriginalStart = text.startOffset + text.selectionStart;
        selectionEdge = selectionOriginalEnd = text.startOffset + text.selectionEnd;
        return true;
    }

    boolean extendTextSelection(int direction) {
        invalidateLearning();
        if (selectionGeneration != mEditorGeneration || selectionConnection!=getCurrentInputConnection() || (direction != -1 && direction != 1)) return false;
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
        boolean current = selectionGeneration == mEditorGeneration && canDictate()
                && selectionConnection!=null && selectionConnection==getCurrentInputConnection();
        selectionGeneration = -1;selectionConnection=null;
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

    /** Single explicit copy. Confirm the actual system clip before recording its history. */
    private int copyPlainText(String text,long generation,InputConnection connection){
        if(text==null||text.isEmpty())return R.string.clipboard_no_selection;
        if(generation!=mEditorGeneration||connection==null||connection!=getCurrentInputConnection()
                ||!isClipboardHistoryAllowed())return R.string.clipboard_unavailable;
        try{
            ClipboardManager manager=clipboardManager();
            if(manager==null)return R.string.clipboard_copy_unconfirmed;
            manager.setPrimaryClip(ClipData.newPlainText("",text));
            ClipData saved=manager.getPrimaryClip();
            CharSequence actual=saved==null||saved.getItemCount()!=1?null:saved.getItemAt(0).getText();
            if(actual==null||!text.contentEquals(actual))return R.string.clipboard_copy_unconfirmed;
            boolean recorded=false;
            try{recorded=ClipboardHistory.valid(text)&&clipboardHistory().record(text);}
            catch(RuntimeException ignored){}
            if(recorded)TvBridgeClipboardImport.markOrdinaryAlreadyRemembered(this,saved);
            return recorded?R.string.clipboard_copied:R.string.clipboard_copied_without_history;
        }catch(RuntimeException ignored){return R.string.clipboard_copy_unconfirmed;}
    }

    /** Standalone Copy for text selected in the current editable, non-sensitive field. */
    int copySelectedText() {
        invalidateLearning();
        InputConnection connection=getCurrentInputConnection();
        long generation=mEditorGeneration;
        if(connection==null||!isClipboardHistoryAllowed())return R.string.clipboard_unavailable;
        try{
            CharSequence selected=connection.getSelectedText(0);
            return copyPlainText(selected==null?null:selected.toString(),generation,connection);
        }catch(RuntimeException ignored){return R.string.clipboard_no_selection;}
    }

    /** Second OK in selection mode. Match the current exact range, never cached content. */
    int copySelectionOnConfirm(){
        invalidateLearning();
        InputConnection connection=getCurrentInputConnection();
        if(selectionGeneration!=mEditorGeneration||selectionConnection==null
                ||selectionConnection!=connection||!canDictate())return R.string.clipboard_unavailable;
        android.view.inputmethod.ExtractedText snapshot=selectionSnapshot();
        if(snapshot==null)return R.string.clipboard_no_selection;
        String text=ClipboardSelectionRange.freshText(selectionGeneration,mEditorGeneration,
                selectionAnchor,selectionEdge,snapshot.text,snapshot.startOffset,
                snapshot.selectionStart,snapshot.selectionEnd);
        if(text==null)return R.string.clipboard_no_selection;
        try{
            // If the editor separately exposes selected text, it must agree with the
            // fresh range extraction. A null result does not invalidate that exact range.
            CharSequence selected=connection.getSelectedText(0);
            if(selected!=null&&selected.length()>0&&!text.contentEquals(selected))return R.string.clipboard_no_selection;
        }catch(RuntimeException ignored){return R.string.clipboard_no_selection;}
        int result=copyPlainText(text,selectionGeneration,connection);
        if((result==R.string.clipboard_copied||result==R.string.clipboard_copied_without_history)
                &&selectionGeneration==mEditorGeneration&&connection==getCurrentInputConnection()){
            // Copy is confirmed: collapse at the selected edge without modifying text.
            try{connection.setSelection(selectionEdge,selectionEdge);}catch(RuntimeException ignored){}
        }
        return result;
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

    boolean insertRemoteText(long editorGeneration,String text) {
        invalidateLearning();
        if(editorGeneration!=mEditorGeneration || !canDictate() || text==null || text.trim().isEmpty())return false;
        InputConnection c=getCurrentInputConnection();
        if(c==null)return false;
        try {
            RemoteLearningCandidate candidate=null;
            if(learningAllowed()) {
                EditorInfo info=getCurrentInputEditorInfo();
                if(info!=null) candidate=RemoteLearningCandidate.capture(LocalWordLearning.modeFor(info.inputType),currentLearningContext(),text,
                        c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),c.getTextAfterCursor(1,0),selection(c));
            }
            if(candidate!=null) {
                // Stage only. The paired relay's own commit cannot save a dictionary entry.
                words();
                mPendingLearningCommit=new TypedLearningCommit(mEditorGeneration,candidate.evidence,candidate,false,candidate.mode,candidate.context);
            }
            if(!c.commitText(text,1)) { invalidateLearning();return false; }
            if(candidate!=null && !resolveLearningCommit(false))mHandler.postDelayed(confirmLearningCommit,24);
            mEnterSpaceBeforeCommitting=false;
            clearSuggestionsDelayed();
            requestPreviewRefresh();
            return true;
        } catch(RuntimeException ignored) { invalidateLearning();return false; }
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
        finishHardwareLearning(true);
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
                    if (mSuggestionsFactory.isDomainRow(keyCode,text)) {
                        selectEmailDomain(connection,text);
                        mEnterSpaceBeforeCommitting=false;
                        updateSuggestions=true;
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
                    int commitMode=currentLearningMode(),commitContext=currentLearningContext();
                    LearningDiagnostics.Path actionPath=currentDiagnosticAction();
                    boolean diagnosticEligible=learningAllowed();
                    RemoteLearningCandidate confirmedRemote = type == InputListener.ENTRY_TYPE_ACTION ? takeRemoteLearningCandidate(connection) : null;
                    String completed = type == InputListener.ENTRY_TYPE_ACTION && confirmedRemote==null ? completedLearningWord(connection) : null;
                    if(diagnosticEligible){
                        learningDiagnostic(LearningDiagnostics.Event.ACTION_REQUESTED,actionPath,commitMode,commitContext);
                        learningDiagnostic(completed!=null||confirmedRemote!=null?LearningDiagnostics.Event.CANDIDATE_VERIFIED:
                                LearningDiagnostics.Event.CANDIDATE_UNAVAILABLE,actionPath,commitMode,commitContext);
                    }
                    boolean result = sendDefaultEditorAction(true);
                    if (result) {
                        hideWindow(); // SmartYouTubeTV: hide kbd on search page fix
                    } else {
                        // Same fallback event as LeanbackUtils.sendEnterKey, but keep the acceptance result.
                        actionPath=LearningDiagnostics.Path.ENTER_FALLBACK;
                        result=connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_ENTER));
                    }
                    if(diagnosticEligible)
                        learningDiagnostic(result?LearningDiagnostics.Event.ACTION_ACCEPTED:LearningDiagnostics.Event.ACTION_REJECTED,
                                actionPath,commitMode,commitContext);
                    if (result && confirmedRemote!=null) recordRemoteCandidate(confirmedRemote,actionPath);
                    else if (result && completed != null && mLocalWordStore != null)
                        diagnosticSave(mLocalWordStore.record(commitMode,commitContext,completed),actionPath,commitMode,commitContext);
                    else if(diagnosticEligible) diagnosticSave(false,actionPath,commitMode,commitContext);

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
        finishHardwareLearning(false);
        if (newSelStart != newSelEnd) {
            invalidateLearning();
        } else if (mPendingLearningCommit != null) {
            if(resolveLearningCommit(false) && mRelayViewActive && mKeyboardController.areSuggestionsEnabled()) refreshSuggestionRows();
        } else if (newSelStart < oldSelStart) {
            invalidateLearning();
        } else if (newSelStart > oldSelStart + 2 && mLocalWordStore != null && !mLocalWordStore.dictionary.prefix().isEmpty()) {
            // WebView may coalesce forward selection updates after accepted commits.
            // A jump is safe only if the current verified own prefix still matches.
            try {
                InputConnection c=getCurrentInputConnection();
                if(c==null || !mLocalWordStore.dictionary.matches(c.getTextBeforeCursor(LocalWordLearning.MAX_CHARS+1,0),
                        c.getTextAfterCursor(1,0),selection(c))) invalidateLearning();
            } catch(RuntimeException ignored) { invalidateLearning(); }
        }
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
        if(finishingInput) cancelHardwareLearning();
        resetLearning();
        if (mKeyboardController != null && mKeyboardController.isClipboardPanelOpen()) Log.i(TAG, "clipboard history finishInputView finishing=" + finishingInput);
        mRelayViewActive = false;
        mHandler.removeCallbacks(previewRefresh);
        stopRelay();
        ++mEditorGeneration;
        selectionGeneration=-1;selectionConnection=null;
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

        finishHardwareLearning(true);
        boolean fresh=freshUnmodifiedHardwareKey(event);
        if(fresh && keyCode==KeyEvent.KEYCODE_SPACE)
            prepareHardwareLearning(" ",LearningDiagnostics.Path.HARDWARE_SPACE);
        boolean handled=isInputViewShown() && mKeyboardController.onKeyDown(keyCode,event);
        // Enter usually selects the highlighted TV keyboard key; let that path handle Next/Go.
        // Only a pass-through Enter can be observed as a newline in the same editor.
        if(!handled && fresh && (keyCode==KeyEvent.KEYCODE_ENTER || keyCode==KeyEvent.KEYCODE_NUMPAD_ENTER))
            prepareHardwareLearning("\n",LearningDiagnostics.Path.HARDWARE_ENTER);
        return handled || super.onKeyDown(keyCode,event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        //// DOESN'T WORK!!!
        //// Hide keyboard on ESC key: https://github.com/yuliskov/SmartYouTubeTV/issues/142
        //event = mapEscToBack(event);
        //keyCode = mapEscToBack(keyCode);

        boolean handled=isInputViewShown() && mKeyboardController.onKeyUp(keyCode,event) || super.onKeyUp(keyCode,event);
        finishHardwareLearning(false);
        return handled;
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
        ++mHardwareEditorEpoch;
        cancelHardwareLearning();
        resetLearning();
        mLearningSelectionStart = info == null ? -1 : info.initialSelStart;
        mLearningSelectionEnd = info == null ? -1 : info.initialSelEnd;
        if (mKeyboardController != null && mKeyboardController.isClipboardPanelOpen()) Log.i(TAG, "clipboard history startInput restarting=" + restarting);
        mRelayViewActive = false;
        mHandler.removeCallbacks(previewRefresh);
        stopRelay();
        ++mEditorGeneration;
        selectionGeneration=-1;selectionConnection=null;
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
        cancelHardwareLearning();
        resetLearning();
        if (mKeyboardController != null && mKeyboardController.isClipboardPanelOpen()) Log.i(TAG, "clipboard history startInputView restarting=" + restarting);
        long started = System.nanoTime();
        super.onStartInputView(info, restarting);
        mRelayViewActive = true;
        if(learningAllowed()) learningDiagnostic(LearningDiagnostics.Event.EDITOR_ALLOWED,currentDiagnosticAction(),
                currentLearningMode(),currentLearningContext());
        else learningDiagnostic(LearningDiagnostics.Event.EDITOR_BLOCKED,LearningDiagnostics.Path.NONE,-1,0);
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
        ++mHardwareEditorEpoch;
        cancelHardwareLearning();
        resetLearning();
        mRelayViewActive = false;
        mHandler.removeCallbacks(previewRefresh);
        stopRelay();
        ++mEditorGeneration;
        selectionGeneration=-1;selectionConnection=null;
        if (mKeyboardController != null) {
            mKeyboardController.clearInputPreview();
            mKeyboardController.closeDictation();
        }
        super.onFinishInput();
    }

    @Override
    public void onDestroy() {
        ClipboardHistoryObserver.detachIme(this);
        ++mHardwareEditorEpoch;
        cancelHardwareLearning();
        resetLearning();
        mRelayViewActive = false;
        mHandler.removeCallbacks(previewRefresh);
        stopRelay();
        ++mEditorGeneration;
        selectionGeneration=-1;selectionConnection=null;
        if (mKeyboardController != null) {
            mKeyboardController.clearInputPreview();
            mKeyboardController.closeDictation();
        }
        super.onDestroy();
    }

    private void reInitKeyboard() {
        ++mHardwareEditorEpoch;
        cancelHardwareLearning();
        resetLearning();
        initSettings();

        if (mKeyboardController != null) {
            mKeyboardController.initKeyboards();
        }
    }
}
