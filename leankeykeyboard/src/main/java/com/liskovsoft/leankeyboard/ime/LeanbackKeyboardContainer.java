package com.liskovsoft.leankeyboard.ime;

import android.animation.Animator;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.inputmethodservice.Keyboard;
import android.inputmethodservice.Keyboard.Key;
import android.os.Build.VERSION;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.MarginLayoutParams;
import android.view.animation.Animation;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.Transformation;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.RelativeLayout.LayoutParams;
import androidx.core.content.ContextCompat;
import com.liskovsoft.leankeyboard.addons.keyboards.KeyboardManager.KeyboardData;
import com.liskovsoft.leankeyboard.addons.theme.ThemeManager;
import com.liskovsoft.leankeyboard.ime.LeanbackKeyboardController.InputListener;
import com.liskovsoft.leankeyboard.ime.voice.RecognizerView;
import com.liskovsoft.leankeyboard.ime.voice.SpeechLevelSource;
import com.liskovsoft.leankeyboard.activity.settings.KbLayoutActivity;
import com.liskovsoft.leankeyboard.activity.settings.KbSettingsActivity;
import com.liskovsoft.leankeyboard.addons.keyboards.KeyboardManager;
import com.liskovsoft.leankeyboard.helpers.Helpers;
import com.liskovsoft.leankeyboard.utils.LeanKeyPreferences;
import com.liskovsoft.leankeykeyboard.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class LeanbackKeyboardContainer {
    private static final boolean DEBUG = false;
    public static final double DIRECTION_STEP_MULTIPLIER = 1.25D;
    private static final String IME_PRIVATE_OPTIONS_ESCAPE_NORTH = "EscapeNorth=1";
    private static final long MOVEMENT_ANIMATION_DURATION = 150L;
    private static final int MSG_START_INPUT_VIEW = 0;
    protected static final float PHYSICAL_HEIGHT_CM = 5.0F;
    protected static final float PHYSICAL_WIDTH_CM = 12.0F;
    private static final String TAG = "LbKbContainer";
    public static final double TOUCH_MOVE_MIN_DISTANCE = 0.1D;
    public static final int TOUCH_STATE_CLICK = 3;
    public static final int TOUCH_STATE_NO_TOUCH = 0;
    public static final int TOUCH_STATE_TOUCH_MOVE = 2;
    public static final int TOUCH_STATE_TOUCH_SNAP = 1;
    private static final boolean VOICE_SUPPORTED = true;
    public static final Interpolator sMovementInterpolator = new DecelerateInterpolator(1.5F);
    public static final int DIRECTION_UP = 8;
    public static final int DIRECTION_DOWN = 2;
    public static final int DIRECTION_LEFT = 1;
    public static final int DIRECTION_RIGHT = 4;
    private Keyboard mAbcKeyboard;
    private Button mActionButtonView;
    private Button mCopyButton;
    private ClipboardPanel mClipboardPanel;
    private RelayPanel mDictationPanel;
    private RelativeLayout.LayoutParams mBeforeDictationLayout;
    private int mBeforeDictationSuggestions;
    private int mBeforeDictationBackground;
    private final float mAlphaIn;
    private final float mAlphaOut;
    private boolean mAutoEnterSpaceEnabled;
    private boolean mCapCharacters;
    private boolean mCapSentences;
    private boolean mCapWords;
    private final int mClickAnimDur;
    private LeanbackImeService mContext;
    private KeyFocus mCurrKeyInfo = new KeyFocus();
    private DismissListener mDismissListener;
    private KeyFocus mDownKeyInfo = new KeyFocus();
    private CharSequence mEnterKeyText;
    private int mEnterKeyTextResId;
    private boolean mEscapeNorthEnabled;
    private Keyboard mInitialMainKeyboard;
    private KeyboardManager mKeyboardManager;
    private View mKeyboardsContainer;
    private LeanbackKeyboardView mMainKeyboardView;
    private int mMiniKbKeyIndex;
    private Keyboard mNumKeyboard;
    private float mOverestimate;
    private PointF mPhysicalSelectPos = new PointF(2.0F, 0.5F);
    private PointF mPhysicalTouchPos = new PointF(2.0F, 0.5F);
    private LeanbackKeyboardView mPrevView;
    private Rect mRect = new Rect();
    private RelativeLayout mRootView;
    private View mSelector;
    private ImageView mKeySelector;
    private Drawable mKeySelectorSquare;
    private Drawable mKeySelectorStretched;
    private ThemeManager mThemeManager;
    private ScaleAnimation mSelectorAnimation;
    private ValueAnimator mSelectorAnimator;
    private LinearLayout mSuggestions;
    private View mSuggestionsBg;
    private HorizontalScrollView mSuggestionsContainer;
    private boolean mSuggestionsEnabled;
    private boolean mFieldAllowsSuggestions;
    private boolean mInputPreviewEnabled;
    private TextView mInputPreview;
    private boolean mForceDisableSuggestions;
    private Keyboard mSymKeyboard;
    private KeyFocus mTempKeyInfo = new KeyFocus();
    private PointF mTempPoint = new PointF();
    private boolean mTouchDown = false;
    private int mTouchState = TOUCH_STATE_NO_TOUCH;
    private RecognizerView mVoiceButtonView;
    private boolean mVoiceEnabled;
    private VoiceListener mVoiceListener;
    private Float mX;
    private Float mY;

    public LeanbackKeyboardContainer(Context context) {
        mContext = (LeanbackImeService) context;
        final Resources res = mContext.getResources();
        mAlphaIn = res.getFraction(R.fraction.alpha_in, 1, 1);
        mAlphaOut = res.getFraction(R.fraction.alpha_out, 1, 1);
        mRootView = (RelativeLayout) mContext.getLayoutInflater().inflate(R.layout.root_leanback, null);
        mKeyboardsContainer = mRootView.findViewById(R.id.keyboard);
        mSuggestionsBg = mRootView.findViewById(R.id.candidate_background);
        mSuggestionsContainer = (HorizontalScrollView) mRootView.findViewById(R.id.suggestions_container);
        mSuggestions = (LinearLayout) mSuggestionsContainer.findViewById(R.id.suggestions);
        mInputPreview = mSuggestionsContainer.findViewById(R.id.input_preview);
        mMainKeyboardView = (LeanbackKeyboardView) mRootView.findViewById(R.id.main_keyboard);
        mVoiceButtonView = (RecognizerView) mRootView.findViewById(R.id.voice);
        mVoiceButtonView.setSpeechLevelSource(mNativeSpeechLevel);
        mVoiceButtonView.getMicButton().setOnClickListener(v -> finishNativeVoice());
        mActionButtonView = (Button) mRootView.findViewById(R.id.enter);
        mCopyButton = (Button) mRootView.findViewById(R.id.copy_text);
        mCopyButton.setOnClickListener(v -> onCopyClick());
        mCopyButton.setContentDescription(mContext.getString(R.string.clipboard_copy));
        mCopyButton.setText("⧉");
        mSelector = mRootView.findViewById(R.id.selector);
        mKeySelector = mRootView.findViewById(R.id.key_selector);
        mKeySelectorSquare = ContextCompat.getDrawable(mContext, R.drawable.key_selector_square);
        mKeySelectorStretched = ContextCompat.getDrawable(mContext, R.drawable.key_selector);
        mThemeManager = new ThemeManager(mContext, mRootView);
        mSelectorAnimation = new ScaleAnimation((FrameLayout) mSelector);
        mOverestimate = mContext.getResources().getFraction(R.fraction.focused_scale, 1, 1);
        final float scale = context.getResources().getFraction(R.fraction.clicked_scale, 1, 1);
        mClickAnimDur = context.getResources().getInteger(R.integer.clicked_anim_duration);
        mSelectorAnimator = ValueAnimator.ofFloat(1.0F, scale);
        mSelectorAnimator.setDuration(mClickAnimDur);
        mSelectorAnimator.addUpdateListener(animation -> {
            final float value = (Float) animation.getAnimatedValue();
            mSelector.setScaleX(value);
            mSelector.setScaleY(value);
        });
        mKeyboardManager = new KeyboardManager(mContext);
        initKeyboards();
    }

    private void configureFocus(KeyFocus focus, Rect rect, int index, int type) {
        focus.type = type;
        focus.index = index;
        focus.code = 0;
        focus.label = null;
        focus.rect.set(rect);
    }

    /**
     * NOTE: Initialize {@link KeyFocus} with values
     * @param focus {@link KeyFocus} to configure
     * @param rect {@link Rect}
     * @param index key index
     * @param key {@link Key}
     * @param type {@link KeyFocus#type} constant
     */
    private void configureFocus(KeyFocus focus, Rect rect, int index, Key key, int type) {
        focus.type = type;
        if (key != null) {
            if (key.codes != null) {
                focus.code = key.codes[0];
            } else {
                focus.code = 0;
            }

            focus.index = index;
            focus.label = key.label;
            focus.rect.left = key.x + rect.left;
            focus.rect.top = key.y + rect.top;
            focus.rect.right = focus.rect.left + key.width;
            focus.rect.bottom = focus.rect.top + key.height;
        }
    }

    private void escapeNorth() {
        mDismissListener.onDismiss(false);
    }

    private PointF getAlignmentPosition(final float posXCm, final float posYCm, final PointF result) {
        final float width = (float) (mRootView.getWidth() - mRootView.getPaddingRight() - mRootView.getPaddingLeft());
        final float height = (float) (mRootView.getHeight() - mRootView.getPaddingTop() - mRootView.getPaddingBottom());
        final float size = mContext.getResources().getDimension(R.dimen.selector_size);
        result.x = posXCm / PHYSICAL_WIDTH_CM * (width - size) + (float) mRootView.getPaddingLeft();
        result.y = posYCm / PHYSICAL_HEIGHT_CM * (height - size) + (float) mRootView.getPaddingTop();
        return result;
    }

    private void getPhysicalPosition(final float x, final float y, final PointF position) {
        float width = (float) (mSelector.getWidth() / 2);
        float height = (float) (mSelector.getHeight() / 2);
        float posXCm = (float) (mRootView.getWidth() - mRootView.getPaddingRight() - mRootView.getPaddingLeft());
        float posYCm = (float) (mRootView.getHeight() - mRootView.getPaddingTop() - mRootView.getPaddingBottom());
        float size = mContext.getResources().getDimension(R.dimen.selector_size);
        position.x = (x - width - (float) mRootView.getPaddingLeft()) * PHYSICAL_WIDTH_CM / (posXCm - size);
        position.y = (y - height - (float) mRootView.getPaddingTop()) * PHYSICAL_HEIGHT_CM / (posYCm - size);
    }

    private PointF getTouchSnapPosition() {
        PointF position = new PointF();
        getPhysicalPosition((float) mCurrKeyInfo.rect.centerX(), (float) mCurrKeyInfo.rect.centerY(), position);
        return position;
    }

    public void initKeyboards() {
        mKeyboardManager.load();
        updateAddonKeyboard();
    }

    public void prepareForHide() {
        closeDictation();
        closeClipboardPanel();
        dismissMiniKeyboard();
        clearInputPreview();
        clearSuggestions();
        mSelectorAnimator.cancel();
        setTouchStateInternal(TOUCH_STATE_NO_TOUCH);
        mMainKeyboardView.setFocus(-1, false);
    }

    private boolean isMatch(Locale var1, Locale[] var2) {
        int var4 = var2.length;

        for (int var3 = 0; var3 < var4; ++var3) {
            Locale var5 = var2[var3];
            if ((TextUtils.isEmpty(var5.getLanguage()) || TextUtils.equals(var1.getLanguage(), var5.getLanguage())) && (TextUtils.isEmpty
                    (var5.getCountry()) || TextUtils.equals(var1.getCountry(), var5.getCountry()))) {
                return true;
            }
        }

        return false;
    }

    /**
     * NOTE: Move focus to specified key
     * @param index key index
     * @param type {@link KeyFocus#type} constant
     */
    private void moveFocusToIndex(int index, int type) {
        Key key = mMainKeyboardView.getKey(index);
        configureFocus(mTempKeyInfo, mRect, index, key, type);
        setTouchState(TOUCH_STATE_NO_TOUCH);
        setKbFocus(mTempKeyInfo, true, true);
    }

    private void offsetRect(Rect rect, View view) {
        rect.left = 0;
        rect.top = 0;
        rect.right = view.getWidth();
        rect.bottom = view.getHeight();
        mRootView.offsetDescendantRectToMyCoords(view, rect);
    }

    private void onToggleCapsLock() {
        onShiftDoubleClick(isCapsLockOn());
    }

    /**
     * NOTE: Init currently displayed keyboard<br/>
     * All keyboard settings applied here<br/>
     * This method is called constantly on new field
     * @param res resources (not used)
     * @param info current ime attributes
     */
    private void setImeOptions(Resources res, EditorInfo info) {
        // do not erase last keyboard
        if (mInitialMainKeyboard == null) {
            mInitialMainKeyboard = mAbcKeyboard;
        }

        mInputPreviewEnabled = EditorPreviewPolicy.allowsPreview(info.inputType, info.imeOptions,
                info.fieldName, info.hintText, info.label);
        mFieldAllowsSuggestions = EditorPreviewPolicy.allowsSuggestions(info.inputType, info.imeOptions,
                info.fieldName, info.hintText, info.label);
        mSuggestionsEnabled = true;
        mAutoEnterSpaceEnabled = false;
        mVoiceEnabled = true;
        mEscapeNorthEnabled = false;

        switch (LeanbackUtils.getInputTypeClass(info)) {
            case InputType.TYPE_CLASS_TEXT:
                switch (LeanbackUtils.getInputTypeVariation(info)) {
                    case InputType.TYPE_DATETIME_VARIATION_DATE:
                    case InputType.TYPE_DATETIME_VARIATION_TIME:
                    case InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT:
                    case InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS:
                        mSuggestionsEnabled = true;
                        mAutoEnterSpaceEnabled = false;
                        mVoiceEnabled = true;
                        mInitialMainKeyboard = mAbcKeyboard;
                        break;
                    case InputType.TYPE_TEXT_VARIATION_PERSON_NAME:
                    case InputType.TYPE_TEXT_VARIATION_PASSWORD:
                    case InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:
                    case InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD:
                        mSuggestionsEnabled = true; // use suggestion widget as input indicator
                        mVoiceEnabled = false;
                        mInitialMainKeyboard = mAbcKeyboard;
                }
                break;
            case InputType.TYPE_CLASS_NUMBER:
            case InputType.TYPE_CLASS_PHONE:
            case InputType.TYPE_CLASS_DATETIME:
                mSuggestionsEnabled = true;
                mVoiceEnabled = false;
                mInitialMainKeyboard = mAbcKeyboard;
        }

        mSuggestionsEnabled = mSuggestionsEnabled && mFieldAllowsSuggestions;

        // NOTE: bug fix: any field: first char in upper case
        //if (!mAutoEnterSpaceEnabled) {
        //    if ((info.inputType & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0) {
        //        mCapSentences = true;
        //    }
        //}

        if (mAutoEnterSpaceEnabled && !mSuggestionsEnabled) {
            mAutoEnterSpaceEnabled = false;
        }

        // NOTE: bug fix: any field: first char in upper case
        //if ((info.inputType & InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0 ||
        //    LeanbackUtils.getInputTypeVariation(info) == InputType.TYPE_TEXT_VARIATION_PERSON_NAME) {
        //    mCapWords = true;
        //}

        // NOTE: bug fix: password field: all chars in upper case
        //if ((info.inputType & InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0) {
        //    mCapCharacters = true;
        //}

        if (mForceDisableSuggestions) {
            mSuggestionsEnabled = false;
        }

        if (info.privateImeOptions != null) {
            if (info.privateImeOptions.contains(IME_PRIVATE_OPTIONS_ESCAPE_NORTH)) {
                mEscapeNorthEnabled = true;
            }
        }

        mEnterKeyText = info.actionLabel;
        if (TextUtils.isEmpty(mEnterKeyText)) {
            switch (LeanbackUtils.getImeAction(info)) {
                case EditorInfo.IME_ACTION_GO:
                    mEnterKeyTextResId = R.string.label_go_key;
                    return;
                case EditorInfo.IME_ACTION_SEARCH:
                    mEnterKeyTextResId = R.string.label_search_key;
                    return;
                case EditorInfo.IME_ACTION_SEND:
                    mEnterKeyTextResId = R.string.label_send_key;
                    return;
                case EditorInfo.IME_ACTION_NEXT:
                    mEnterKeyTextResId = R.string.label_next_key;
                    return;
                default:
                    mEnterKeyTextResId = R.string.label_done_key;
            }
        }

    }

    /**
     * Move focus to specified key
     * @param focus key that will be focused
     * @param forceFocusChange force focus
     * @param animate animate transition
     */
    private void setKbFocus(final KeyFocus focus, final boolean forceFocusChange, final boolean animate) {
        boolean clicked = true;
        if (!focus.equals(mCurrKeyInfo) || forceFocusChange) {
            LeanbackKeyboardView prevView = mPrevView;
            mPrevView = null;
            boolean overestimateWidth = false;
            boolean overestimateHeight = false;
            switch (focus.type) {
                case KeyFocus.TYPE_MAIN:
                    boolean showScale = false;
                    overestimateHeight = true;
                    if (focus.code != LeanbackKeyboardView.ASCII_SPACE) {
                        overestimateWidth = true;
                        showScale = true;
                    }

                    LeanbackKeyboardView mainView = mMainKeyboardView;
                    int index = focus.index;

                    boolean isClicked = false;
                    if (mTouchState == TOUCH_STATE_CLICK) {
                        isClicked = true;
                    }

                    mainView.setFocus(index, isClicked, showScale);
                    mPrevView = mMainKeyboardView;
                    break;
                case KeyFocus.TYPE_VOICE:
                    mVoiceButtonView.setMicFocused(true);
                    dismissMiniKeyboard();
                    break;
                case KeyFocus.TYPE_COPY:
                    LeanbackUtils.sendAccessibilityEvent(mCopyButton, true);
                    dismissMiniKeyboard();
                    break;
                case KeyFocus.TYPE_ACTION:
                    LeanbackUtils.sendAccessibilityEvent(mActionButtonView, true);
                    dismissMiniKeyboard();
                    break;
                case KeyFocus.TYPE_SUGGESTION:
                    dismissMiniKeyboard();
            }

            if (prevView != null && prevView != mPrevView) {
                if (mTouchState != TOUCH_STATE_CLICK) {
                    clicked = false;
                }

                prevView.setFocus(-1, clicked);
            }

            Rect selectorRect = focus.rect;
            if (focus.type == KeyFocus.TYPE_COPY && focus.rect.height() > 0) {
                // Match the circular/square focus used by the normal icon keys.
                // Keep the actual button bounds unchanged for directional navigation.
                int size = focus.rect.height();
                int left = Math.round(focus.rect.exactCenterX() - size / 2f);
                int top = Math.round(focus.rect.exactCenterY() - size / 2f);
                selectorRect = new Rect(left, top, left + size, top + size);
            }
            setSelectorToFocus(selectorRect, overestimateWidth, overestimateHeight, animate);
            mCurrKeyInfo.set(focus);
        }
    }

    /**
     * Set keyboard shift sate
     * @param state one of the
     * {@link LeanbackKeyboardView#SHIFT_ON SHIFT_ON},
     * {@link LeanbackKeyboardView#SHIFT_OFF SHIFT_OFF},
     * {@link LeanbackKeyboardView#SHIFT_LOCKED SHIFT_LOCKED}
     * constants
     */
    private void setShiftState(int state) {
        mMainKeyboardView.setShiftState(state);
    }

    private void setTouchStateInternal(int state) {
        mTouchState = state;
    }

    /**
     * NOTE: Speech recognizer routine
     * @param context context
     */
    public void alignSelector(final float x, final float y, final boolean playAnimation) {
        final float translatedX = x - (float) (mSelector.getWidth() / 2);
        final float translatedY = y - (float) (mSelector.getHeight() / 2);
        if (!playAnimation) {
            mSelector.setX(translatedX);
            mSelector.setY(translatedY);
        } else {
            mSelector.animate()
                     .x(translatedX)
                     .y(translatedY)
                     .setInterpolator(sMovementInterpolator)
                     .setDuration(MOVEMENT_ANIMATION_DURATION)
                     .start();
        }
    }

    public boolean areSuggestionsEnabled() {
        return mSuggestionsEnabled;
    }

    public void setSuggestionsEnabled(boolean enabled) {
        mSuggestionsEnabled = enabled && mFieldAllowsSuggestions;
        mForceDisableSuggestions = !enabled;
    }

    public void cancelVoiceRecording() {
        closeDictation();
    }

    public void clearSuggestions() {
        mSuggestions.removeAllViews();
        if (getCurrFocus().type == KeyFocus.TYPE_SUGGESTION) {
            resetFocusCursor();
        }
    }

    public boolean dismissMiniKeyboard() {
        return mMainKeyboardView.dismissMiniKeyboard();
    }

    public boolean enableAutoEnterSpace() {
        return mAutoEnterSpaceEnabled;
    }

    /**
     * Initialize {@link KeyFocus focus} variable based on supplied coordinates
     * @param x x coordinates
     * @param y y coordinates
     * @param focus result focus
     * @return whether focus is found or not
     */
    public boolean getBestFocus(final Float x, final Float y, final KeyFocus focus) {
        offsetRect(mRect, mActionButtonView);
        int actionLeft = mRect.left;
        offsetRect(mRect, mMainKeyboardView);
        int keyboardTop = mRect.top;
        Float newX = x;
        if (x == null) {
            newX = mX;
        }

        Float newY = y;
        if (y == null) {
            newY = mY;
        }

        int count = mSuggestions.getChildCount();
        if (newY < (float) keyboardTop && count > 0 && mSuggestionsEnabled) {
            for (actionLeft = 0; actionLeft < count; ++actionLeft) {
                View view = mSuggestions.getChildAt(actionLeft);
                offsetRect(mRect, view);
                if (newX < (float) mRect.right || actionLeft + 1 == count) {
                    view.requestFocus();
                    LeanbackUtils.sendAccessibilityEvent(view.findViewById(R.id.text), true);
                    configureFocus(focus, mRect, actionLeft, KeyFocus.TYPE_SUGGESTION);
                    break;
                }
            }

            return true;
        } else if (newY < (float) keyboardTop && mEscapeNorthEnabled) {
            escapeNorth();
            return false;
        } else if (newX > (float) actionLeft) {
            if (mCopyButton.getVisibility() == View.VISIBLE) {
                offsetRect(mRect, mCopyButton);
                if (newY >= mRect.top) {
                    configureFocus(focus, mRect, 0, KeyFocus.TYPE_COPY);
                    return true;
                }
            }
            offsetRect(mRect, mActionButtonView);
            configureFocus(focus, mRect, 0, KeyFocus.TYPE_ACTION);
            return true;
        } else {
            mX = newX;
            mY = newY;
            offsetRect(mRect, mMainKeyboardView);
            final float left = (float) mRect.left;
            final float top = (float) mRect.top;
            int keyIdx = mMainKeyboardView.getNearestIndex(newX - left, newY - top);
            Key key = mMainKeyboardView.getKey(keyIdx);
            configureFocus(focus, mRect, keyIdx, key, 0);
            return true;
        }
    }

    public LeanbackKeyboardContainer.KeyFocus getCurrFocus() {
        return mCurrKeyInfo;
    }

    public int getCurrKeyCode() {
        int keyCode = 0;
        Key key = getKey(mCurrKeyInfo.type, mCurrKeyInfo.index);
        if (key != null) {
            keyCode = key.codes[0];
        }

        return keyCode;
    }

    public Button getGoButton() {
        return mActionButtonView;
    }

    public Key getKey(int type, int index) {
        return type == KeyFocus.TYPE_MAIN ? this.mMainKeyboardView.getKey(index) : null;
    }

    public void updateCyclicFocus(int dir, KeyFocus oldFocus, KeyFocus newFocus) {
        if (newFocus.type == KeyFocus.TYPE_COPY || oldFocus.type == KeyFocus.TYPE_COPY) return;
        if (oldFocus.equals(newFocus) || LeanbackUtils.isSubmitButton(newFocus)) {
            if (LeanKeyPreferences.instance(mContext).isCyclicNavigationEnabled()) {
                if (dir == DIRECTION_RIGHT || dir == DIRECTION_LEFT) {
                    Rect actionRect = new Rect();
                    offsetRect(actionRect, mActionButtonView);
                    boolean onSameRow = Math.abs(oldFocus.rect.top - actionRect.top) < 20;

                    if (onSameRow && !LeanbackUtils.isSubmitButton(oldFocus)) {
                        // move focus to submit button
                        offsetRect(mRect, mActionButtonView);
                        configureFocus(newFocus, mRect, 0, KeyFocus.TYPE_ACTION);
                    } else {
                        offsetRect(mRect, mMainKeyboardView);
                        float x = dir == DIRECTION_RIGHT ? 0 : mRect.right; // 0 - rightmost position, right - leftmost
                        int keyIdx = mMainKeyboardView.getNearestIndex(x, oldFocus.rect.top - mRect.top);
                        Key key = mMainKeyboardView.getKey(keyIdx);
                        configureFocus(newFocus, mRect, keyIdx, key, 0);
                    }
                } else if (dir == DIRECTION_DOWN || dir == DIRECTION_UP) {
                    if (!LeanbackUtils.isSubmitButton(oldFocus)) {
                        offsetRect(mRect, mMainKeyboardView);
                        float y = dir == DIRECTION_DOWN ? 0 : mRect.bottom; // 0 - topmost position, bottom - downmost
                        int delta = (oldFocus.rect.right - oldFocus.rect.left) / 2; // fix space position
                        int keyIdx = mMainKeyboardView.getNearestIndex(oldFocus.rect.left + delta - mRect.left, y);
                        Key key = mMainKeyboardView.getKey(keyIdx);
                        configureFocus(newFocus, mRect, keyIdx, key, 0);
                    }
                }
            } else if (dir == DIRECTION_UP) {
                // Hide the keyboard when moving focus out of the keyboard
                mContext.hideIme();
            }

            String direction = "UNKNOWN";

            switch (dir) {
                case LeanbackKeyboardContainer.DIRECTION_DOWN:
                    direction = "DOWN";
                    break;
                case LeanbackKeyboardContainer.DIRECTION_LEFT:
                    direction = "LEFT";
                    break;
                case LeanbackKeyboardContainer.DIRECTION_RIGHT:
                    direction = "RIGHT";
                    break;
                case LeanbackKeyboardContainer.DIRECTION_UP:
                    direction = "UP";
                    break;
            }

            Log.d(TAG, "Same key focus found! Direction: " + direction + " Key Label: " + oldFocus.label);
        }
    }

    public boolean getNextFocusInDirection(int direction, KeyFocus startFocus, KeyFocus nextFocus) {
        switch (startFocus.type) {
            case KeyFocus.TYPE_MAIN:
                Key key = getKey(startFocus.type, startFocus.index);
                if (key == null) return false;
                if ((direction & DIRECTION_RIGHT) != 0 && startFocus.code == LeanbackKeyboardView.KEYCODE_CLIPBOARD
                        && mCopyButton.getVisibility() == View.VISIBLE) {
                    offsetRect(mRect, mCopyButton);
                    configureFocus(nextFocus, mRect, 0, KeyFocus.TYPE_COPY);
                    return true;
                }
                float centerDelta = (float) startFocus.rect.height() / 2.0F;
                float centerX = (float) startFocus.rect.centerX();
                float centerY = (float) startFocus.rect.centerY();
                if (startFocus.code == LeanbackKeyboardView.ASCII_SPACE) {
                    centerX = mX;
                }

                if ((direction & DIRECTION_LEFT) != 0) {
                    if ((key.edgeFlags & Keyboard.EDGE_LEFT) == 0) {
                        centerX = (float) startFocus.rect.left - centerDelta;
                    }
                } else if ((direction & DIRECTION_RIGHT) != 0) {
                    if ((key.edgeFlags & Keyboard.EDGE_RIGHT) != 0) {
                        offsetRect(mRect, mActionButtonView);
                        centerX = (float) mRect.centerX();
                    } else {
                        centerX = (float) startFocus.rect.right + centerDelta;
                    }
                }

                if ((direction & DIRECTION_UP) != 0) {
                    centerDelta = (float) ((double) centerY - (double) startFocus.rect.height() * DIRECTION_STEP_MULTIPLIER);
                } else {
                    centerDelta = centerY;
                    if ((direction & DIRECTION_DOWN) != 0) {
                        centerDelta = (float) ((double) centerY + (double) startFocus.rect.height() * DIRECTION_STEP_MULTIPLIER);
                    }
                }

                getPhysicalPosition(centerX, centerDelta, mTempPoint);
                return getBestFocus(centerX, centerDelta, nextFocus);
            case KeyFocus.TYPE_VOICE:
            default:
                break;
            case KeyFocus.TYPE_COPY:
                if ((direction & DIRECTION_UP) != 0) {
                    offsetRect(mRect, mActionButtonView);
                    configureFocus(nextFocus, mRect, 0, KeyFocus.TYPE_ACTION);
                    return true;
                }
                if ((direction & DIRECTION_LEFT) != 0) {
                    List<Key> keys = mMainKeyboardView.getKeyboard().getKeys();
                    offsetRect(mRect, mMainKeyboardView);
                    for (int i = 0; i < keys.size(); i++) {
                        Key candidate = keys.get(i);
                        if (candidate.codes[0] == LeanbackKeyboardView.KEYCODE_CLIPBOARD) {
                            configureFocus(nextFocus, mRect, i, candidate, KeyFocus.TYPE_MAIN);
                            return true;
                        }
                    }
                    return getBestFocus((float) (mRect.right - 1), (float) startFocus.rect.centerY(), nextFocus);
                }
                nextFocus.set(startFocus);
                return true;
            case KeyFocus.TYPE_ACTION:
                if ((direction & DIRECTION_DOWN) != 0 && mCopyButton.getVisibility() == View.VISIBLE) {
                    offsetRect(mRect, mCopyButton);
                    configureFocus(nextFocus, mRect, 0, KeyFocus.TYPE_COPY);
                    return true;
                }
                offsetRect(mRect, mMainKeyboardView);
                if ((direction & DIRECTION_LEFT) != 0) {
                    return getBestFocus((float) mRect.right, null, nextFocus);
                }

                if ((direction & DIRECTION_UP) != 0) {
                    offsetRect(mRect, mSuggestions);
                    return getBestFocus((float) startFocus.rect.centerX(), (float) mRect.centerY(), nextFocus);
                }
                break;
            case KeyFocus.TYPE_SUGGESTION:
                if ((direction & DIRECTION_DOWN) != 0) {
                    offsetRect(mRect, mMainKeyboardView);
                    return getBestFocus((float) startFocus.rect.centerX(), (float) mRect.top, nextFocus);
                }

                if ((direction & DIRECTION_UP) != 0) {
                    if (mEscapeNorthEnabled) {
                        escapeNorth();
                        return true;
                    }
                } else {
                    boolean left = (direction & DIRECTION_LEFT) != 0;

                    boolean right = (direction & DIRECTION_RIGHT) != 0;

                    if (left || right) {
                        offsetRect(mRect, mRootView);
                        MarginLayoutParams params = (MarginLayoutParams) mSuggestionsContainer.getLayoutParams();
                        int leftCalc = mRect.left + params.leftMargin;
                        int rightCalc = mRect.right - params.rightMargin;
                        int focusIdx = startFocus.index;
                        byte delta;
                        if (left) {
                            delta = -1;
                        } else {
                            delta = 1;
                        }

                        int suggestIdx = focusIdx + delta;
                        View suggestion = mSuggestions.getChildAt(suggestIdx);
                        if (suggestion != null) {
                            offsetRect(mRect, suggestion);
                            if (mRect.left < leftCalc && mRect.right > rightCalc) {
                                mRect.left = leftCalc;
                                mRect.right = rightCalc;
                            } else if (mRect.left < leftCalc) {
                                mRect.right = mRect.width() + leftCalc;
                                mRect.left = leftCalc;
                            } else if (mRect.right > rightCalc) {
                                mRect.left = rightCalc - mRect.width();
                                mRect.right = rightCalc;
                            }

                            suggestion.requestFocus();
                            LeanbackUtils.sendAccessibilityEvent(suggestion.findViewById(R.id.text), true);
                            configureFocus(nextFocus, mRect, suggestIdx, KeyFocus.TYPE_SUGGESTION);
                            return true;
                        }
                    }
                }
        }

        return true;
    }

    public CharSequence getSuggestionText(int idx) {
        CharSequence result = null;
        if (idx >= 0) {
            if (idx < mSuggestions.getChildCount()) {
                Button btn = mSuggestions.getChildAt(idx).findViewById(R.id.text);
                if (btn != null) {
                    result = btn.getText();
                }
            }
        }

        return result;
    }

    public int getTouchState() {
        return mTouchState;
    }

    public RelativeLayout getView() {
        return mRootView;
    }

    public boolean isCapsLockOn() {
        return mMainKeyboardView.getShiftState() == LeanbackKeyboardView.SHIFT_LOCKED;
    }

    public boolean isCurrKeyShifted() {
        return mMainKeyboardView.isShifted();
    }

    public boolean isMiniKeyboardOnScreen() {
        return mMainKeyboardView.isMiniKeyboardOnScreen();
    }

    public boolean isVoiceEnabled() {
        return mVoiceEnabled;
    }

    public boolean isVoiceVisible() {
        return mDictationPanel != null || nativeRecognizer != null;
    }

    public void onInitInputView() {
        if (mDictationPanel != null || mClipboardPanel != null || nativeRecognizer != null) return;
        resetFocusCursor();
        mSelector.setVisibility(View.VISIBLE);
    }

    public boolean onKeyLongPress() {
        if (mCurrKeyInfo.type == KeyFocus.TYPE_COPY) return true;
        int keyCode = mCurrKeyInfo.code;
        if (keyCode == LeanbackKeyboardView.KEYCODE_VOICE && mCurrKeyInfo.type == KeyFocus.TYPE_MAIN) {
            startVoiceRecording(); // Long press retains relay diagnostics and pairing.
            setTouchState(TOUCH_STATE_NO_TOUCH);
            return true;
        } else if (keyCode == LeanbackKeyboardView.KEYCODE_CLIPBOARD && mCurrKeyInfo.type == KeyFocus.TYPE_MAIN) {
            openClipboardPanel();
            setTouchState(TOUCH_STATE_NO_TOUCH);
            return true;
        } else if (keyCode == LeanbackKeyboardView.KEYCODE_SELECT && mCurrKeyInfo.type == KeyFocus.TYPE_MAIN) {
            if (mContext.selectAllText()) {
                focusCopyButton();
            } else {
                android.widget.Toast.makeText(mContext, R.string.select_unavailable, android.widget.Toast.LENGTH_SHORT).show();
            }
            setTouchState(TOUCH_STATE_NO_TOUCH);
            return true;
        } else if (keyCode == LeanbackKeyboardView.KEYCODE_SHIFT) {
            onToggleCapsLock();
            setTouchState(LeanbackKeyboardContainer.TOUCH_STATE_NO_TOUCH);
            return true;
        } else if (keyCode == LeanbackKeyboardView.ASCII_SPACE) {
            LeanbackUtils.showKeyboardPicker(mContext);
            // Keyboard may stuck on screen. Fixing it...
            mContext.stopSelf();
            // Revert button touch states to normal
            setTouchState(LeanbackKeyboardContainer.TOUCH_STATE_NO_TOUCH);
            return true;
        } else if (keyCode == LeanbackKeyboardView.KEYCODE_LANG_TOGGLE) {
            Helpers.startActivity(mContext, KbSettingsActivity.class);
            mContext.hideIme();
            return true;
        } else {
            if (mCurrKeyInfo.type == KeyFocus.TYPE_MAIN) {
                mMainKeyboardView.onKeyLongPress();
                if (mMainKeyboardView.isMiniKeyboardOnScreen()) {
                    mMiniKbKeyIndex = mCurrKeyInfo.index;
                    moveFocusToIndex(mMainKeyboardView.getBaseMiniKbIndex(), KeyFocus.TYPE_MAIN);
                    return true;
                }
            }

            return false;
        }
    }

    public void onModeChangeClick() {
        dismissMiniKeyboard();
        if (mMainKeyboardView.getKeyboard().equals(mSymKeyboard)) {
            mMainKeyboardView.setKeyboard(mInitialMainKeyboard);
        } else {
            mMainKeyboardView.setKeyboard(mSymKeyboard);
        }
    }

    public void onPeriodEntry() {
        if (mMainKeyboardView.isShifted()) {
            if (!isCapsLockOn() && !mCapCharacters && !mCapWords && !mCapSentences) {
                setShiftState(LeanbackKeyboardView.SHIFT_OFF);
            }
        } else if (isCapsLockOn() || mCapCharacters || mCapWords || mCapSentences) {
            setShiftState(LeanbackKeyboardView.SHIFT_ON);
        }
    }

    public void onShiftClick() {
        byte state;
        if (mMainKeyboardView.isShifted()) {
            state = LeanbackKeyboardView.SHIFT_OFF;
        } else {
            state = LeanbackKeyboardView.SHIFT_ON;
        }

        setShiftState(state);
    }

    public void onShiftDoubleClick(boolean wasCapsLockOn) {
        byte state;
        if (wasCapsLockOn) {
            state = LeanbackKeyboardView.SHIFT_OFF;
        } else {
            state = LeanbackKeyboardView.SHIFT_LOCKED;
        }

        setShiftState(state);
    }

    public void onSpaceEntry() {
        if (mMainKeyboardView.isShifted()) {
            if (!isCapsLockOn() && !mCapCharacters && !mCapWords) {
                setShiftState(LeanbackKeyboardView.SHIFT_OFF);
            }
        } else if (isCapsLockOn() || mCapCharacters || mCapWords) {
            setShiftState(LeanbackKeyboardView.SHIFT_ON);
        }
    }

    public void onStartInput(EditorInfo info) {
        closeDictation();
        closeClipboardPanel();
        setImeOptions(mContext.getResources(), info);
        clearInputPreview();
        clearSuggestions();
    }

    @SuppressLint("NewApi")
    public void onStartInputView() {
        if (mKeyboardManager.needsReload() || mMainKeyboardView.getKeyboard() == null) updateAddonKeyboard();
        closeDictation();
        closeClipboardPanel();
        mCopyButton.setVisibility(View.VISIBLE);
        clearSuggestions();
        LayoutParams params = (LayoutParams) mKeyboardsContainer.getLayoutParams();
        mInputPreview.setVisibility(mInputPreviewEnabled ? View.VISIBLE : View.GONE);
        mInputPreview.setMaxWidth(Math.max(1, (int) (mContext.getResources().getDisplayMetrics().widthPixels *
                (mSuggestionsEnabled ? 0.46f : 0.80f))));
        mThemeManager.updateSuggestionsTheme();
        if (mSuggestionsEnabled || mInputPreviewEnabled) {
            params.removeRule(RelativeLayout.ALIGN_PARENT_TOP);
            mSuggestionsContainer.setVisibility(View.VISIBLE);
            mSuggestionsBg.setVisibility(View.VISIBLE);
        } else {
            params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            mSuggestionsContainer.setVisibility(View.GONE);
            mSuggestionsBg.setVisibility(View.GONE);
        }

        mKeyboardsContainer.setLayoutParams(params);
        mMainKeyboardView.setKeyboard(mInitialMainKeyboard);
        if (mMainKeyboardView.getChildCount() == 0) mMainKeyboardView.invalidateAllKeys();
        mVoiceButtonView.setMicEnabled(mVoiceEnabled);
        resetVoice();
        dismissMiniKeyboard();
        if (!TextUtils.isEmpty(mEnterKeyText)) {
            mActionButtonView.setText(mEnterKeyText);
            mActionButtonView.setContentDescription(mEnterKeyText);
        } else {
            mActionButtonView.setText(mEnterKeyTextResId);
            mActionButtonView.setContentDescription(mContext.getString(mEnterKeyTextResId));
        }

        if (mCapCharacters) {
            setShiftState(LeanbackKeyboardView.SHIFT_LOCKED);
        } else if (!mCapSentences && !mCapWords) {
            setShiftState(LeanbackKeyboardView.SHIFT_OFF);
        } else {
            setShiftState(LeanbackKeyboardView.SHIFT_ON);
        }
    }

    public void onTextEntry() {
        if (mMainKeyboardView.isShifted()) {
            if (!isCapsLockOn() && !mCapCharacters) {
                setShiftState(LeanbackKeyboardView.SHIFT_OFF);
            }
        } else if (isCapsLockOn() || mCapCharacters) {
            setShiftState(LeanbackKeyboardView.SHIFT_LOCKED);
        }

        if (dismissMiniKeyboard()) {
            moveFocusToIndex(mMiniKbKeyIndex, KeyFocus.TYPE_MAIN);
        }

    }

    public void onVoiceClick() {
        startNativeVoice();
    }

    private android.speech.SpeechRecognizer nativeRecognizer;
    private final SpeechLevelSource mNativeSpeechLevel = new SpeechLevelSource();
    private final android.os.Handler mNativeVoiceHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable mNativeVoiceTimeout = () -> stopNativeVoice();

    public void startNativeVoice() {
        if (!mVoiceEnabled || !mContext.canDictate() || nativeRecognizer != null
                || mDictationPanel != null || mClipboardPanel != null) return;
        if (mContext.checkCallingOrSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            android.widget.Toast.makeText(mContext, "Enable microphone permission in Android settings", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(mContext)) {
            android.widget.Toast.makeText(mContext, "Speech recognition unavailable", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final long generation = mContext.editorGeneration();
        try {
            final android.speech.SpeechRecognizer recognizer =
                    android.speech.SpeechRecognizer.createSpeechRecognizer(mContext);
            nativeRecognizer = recognizer;
            mNativeSpeechLevel.reset();
            mVoiceButtonView.setMicEnabled(true);
            mVoiceButtonView.setVisibility(View.VISIBLE);
            mVoiceButtonView.setAlpha(mAlphaIn);
            mVoiceButtonView.showInitializingMic();
            mMainKeyboardView.setVisibility(View.INVISIBLE);
            mActionButtonView.setVisibility(View.INVISIBLE);
            mCopyButton.setVisibility(View.INVISIBLE);
            mSelector.setVisibility(View.INVISIBLE);
            recognizer.setRecognitionListener(new android.speech.RecognitionListener() {
                private boolean current() { return nativeRecognizer == recognizer; }
                public void onReadyForSpeech(android.os.Bundle b) {
                    if (current()) mVoiceButtonView.showListening();
                }
                public void onBeginningOfSpeech() {
                    if (current()) mVoiceButtonView.showRecording();
                }
                public void onRmsChanged(float rms) {
                    if (current()) mNativeSpeechLevel.setSpeechLevel(Math.max(0, Math.min(100, Math.round(rms * 10))));
                }
                public void onBufferReceived(byte[] b) {}
                public void onEndOfSpeech() {
                    if (current()) mVoiceButtonView.showRecognizing();
                }
                public void onError(int error) {
                    if (current()) stopNativeVoice();
                }
                public void onResults(android.os.Bundle b) {
                    if (!current()) return;
                    java.util.ArrayList<String> results = b == null ? null :
                            b.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);
                    stopNativeVoice();
                    if (results != null && !results.isEmpty()) mContext.insertDictationText(generation, results.get(0));
                }
                public void onPartialResults(android.os.Bundle b) {}
                public void onEvent(int type, android.os.Bundle b) {}
            });
            android.content.Intent intent = new android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            recognizer.startListening(intent);
            mNativeVoiceHandler.postDelayed(mNativeVoiceTimeout, 75000);
        } catch (RuntimeException e) { stopNativeVoice(); }
    }

    private void finishNativeVoice() {
        if (nativeRecognizer == null) return;
        try {
            mVoiceButtonView.showRecognizing();
            nativeRecognizer.stopListening();
        } catch (RuntimeException e) { stopNativeVoice(); }
    }

    private void stopNativeVoice() {
        android.speech.SpeechRecognizer recognizer = nativeRecognizer;
        nativeRecognizer = null;
        mNativeVoiceHandler.removeCallbacks(mNativeVoiceTimeout);
        if (recognizer == null) return;
        try { recognizer.cancel(); } catch (RuntimeException ignored) {}
        try { recognizer.destroy(); } catch (RuntimeException ignored) {}
        mNativeSpeechLevel.reset();
        mVoiceButtonView.showNotListening();
        resetVoice();
        mSelector.setVisibility(View.VISIBLE);
    }

    public void resetFocusCursor() {
        offsetRect(mRect, mMainKeyboardView);
        mX = (float) ((double) mRect.left + (double) mRect.width() * 0.45D);
        mY = (float) ((double) mRect.top + (double) mRect.height() * 0.375D);
        getBestFocus(mX, mY, mTempKeyInfo);
        setKbFocus(mTempKeyInfo, true, false);
        setTouchStateInternal(0);
        mSelectorAnimator.reverse();
        mSelectorAnimator.end();
    }

    public void resetVoice() {
        mMainKeyboardView.setAlpha(mAlphaIn);
        mActionButtonView.setAlpha(mAlphaIn);
        mCopyButton.setAlpha(mAlphaIn);
        mVoiceButtonView.setAlpha(mAlphaOut);
        mMainKeyboardView.setVisibility(View.VISIBLE);
        mActionButtonView.setVisibility(View.VISIBLE);
        mCopyButton.setVisibility(View.VISIBLE);
        mVoiceButtonView.setVisibility(View.INVISIBLE);
    }

    public void setDismissListener(DismissListener listener) {
        mDismissListener = listener;
    }

    public void setFocus(KeyFocus focus) {
        setKbFocus(focus, false, true);
    }

    public void setFocus(KeyFocus focus, final boolean animate) {
        setKbFocus(focus, false, animate);
    }

    /**
     * NOTE: Draw selection over the focused key.<br/>
     * Show selection animation when moving from one button to another.
     */
    public void setSelectorToFocus(Rect rect, boolean overestimateWidth, boolean overestimateHeight, boolean animate) {
        if (mSelector.getWidth() != 0 && mSelector.getHeight() != 0 && rect.width() != 0 && rect.height() != 0) {
            final float width = (float) rect.width();
            final float height = (float) rect.height();
            float heightOver = height;
            if (overestimateHeight) {
                heightOver = height * mOverestimate;
            }

            float widthOver = width;
            if (overestimateWidth) {
                widthOver = width * mOverestimate;
            }

            float deltaY = heightOver;
            float deltaX = widthOver;
            float maxDelta = Math.max(widthOver, heightOver);
            float minDelta = Math.min(widthOver, heightOver);
            if ((double) (maxDelta / minDelta) < 1.1D) {
                deltaY = maxDelta;
                deltaX = maxDelta;
            }

            final float x = rect.exactCenterX() - deltaX / 2.0F;
            final float y = rect.exactCenterY() - deltaY / 2.0F;
            mSelectorAnimation.cancel();

            // Fix 9-patch stretching for square keys (especially on large keyboard).
            if (Math.abs(deltaX - deltaY) < 1) { // is square
                mKeySelector.setBackground(mKeySelectorSquare);
            } else {
                mKeySelector.setBackground(mKeySelectorStretched);
            }

            if (animate) {
                mSelectorAnimation.reset();
                mSelectorAnimation.setAnimationBounds(x, y, deltaX, deltaY);
                mSelector.startAnimation(mSelectorAnimation);
            } else {
                mSelectorAnimation.setValues(x, y, deltaX, deltaY);
            }
        }
    }

    /**
     * Set touch state
     * @param state state e.g. {@link LeanbackKeyboardContainer#TOUCH_STATE_CLICK LeanbackKeyboardContainer.TOUCH_STATE_CLICK}
     */
    public void setTouchState(final int state) {
        switch (state) {
            case TOUCH_STATE_NO_TOUCH:
                if (mTouchState == TOUCH_STATE_TOUCH_MOVE || mTouchState == TOUCH_STATE_CLICK) {
                    mSelectorAnimator.reverse();
                }
                break;
            case TOUCH_STATE_TOUCH_SNAP:
                if (mTouchState == TOUCH_STATE_CLICK) {
                    mSelectorAnimator.reverse();
                } else if (mTouchState == TOUCH_STATE_TOUCH_MOVE) {
                    mSelectorAnimator.reverse();
                }
                break;
            case TOUCH_STATE_TOUCH_MOVE:
                if (mTouchState == TOUCH_STATE_NO_TOUCH || mTouchState == TOUCH_STATE_TOUCH_SNAP) {
                    mSelectorAnimator.start();
                }
                break;
            case TOUCH_STATE_CLICK:
                if (mTouchState == TOUCH_STATE_NO_TOUCH || mTouchState == TOUCH_STATE_TOUCH_SNAP) {
                    mSelectorAnimator.start();
                }
        }

        setTouchStateInternal(state);
        setKbFocus(mCurrKeyInfo, true, true);
    }

    public void setVoiceListener(VoiceListener listener) {
        mVoiceListener = listener;
    }

    public void startVoiceRecording() {
        if (mDictationPanel != null || mClipboardPanel != null || nativeRecognizer != null) return;

        final RelayPanel panel;
        try { panel = new RelayPanel(mContext, this::closeDictation); }
        catch (RuntimeException ignored) {
            android.widget.Toast.makeText(mContext, R.string.relay_error, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        dismissMiniKeyboard();
        mBeforeDictationLayout = (RelativeLayout.LayoutParams) mKeyboardsContainer.getLayoutParams();
        mBeforeDictationSuggestions = mSuggestionsContainer.getVisibility();
        mBeforeDictationBackground = mSuggestionsBg.getVisibility();
        mSuggestionsContainer.setVisibility(View.GONE);
        mSuggestionsBg.setVisibility(View.GONE);
        mDictationPanel = panel;
        panel.setId(R.id.dictation_panel);
        RelativeLayout.LayoutParams panelParams = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, panel.height());
        panelParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        mRootView.addView(panel, panelParams);
        RelativeLayout.LayoutParams keyboardParams = new RelativeLayout.LayoutParams(
                mBeforeDictationLayout.width, mBeforeDictationLayout.height);
        keyboardParams.setMargins(mBeforeDictationLayout.leftMargin, mBeforeDictationLayout.topMargin,
                mBeforeDictationLayout.rightMargin, mBeforeDictationLayout.bottomMargin);
        keyboardParams.addRule(RelativeLayout.BELOW, R.id.dictation_panel);
        keyboardParams.addRule(RelativeLayout.CENTER_HORIZONTAL);
        mKeyboardsContainer.setLayoutParams(keyboardParams);
        panel.bringToFront();
        mSelector.setVisibility(View.INVISIBLE);
        panel.start();
    }

    public boolean handleDictationKeyUp(int keyCode) {
        if (nativeRecognizer != null) {
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK || keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
                stopNativeVoice();
            } else if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
                finishNativeVoice();
            }
            return true;
        }
        return mDictationPanel != null && mDictationPanel.onRemoteKeyUp(keyCode);
    }

    public void closeDictation() {
        closeSelection(false);
        stopNativeVoice();
        RelayPanel panel = mDictationPanel;
        if (panel == null) return;
        mDictationPanel = null;
        panel.dispose();
        mRootView.removeView(panel);
        if (mBeforeDictationLayout != null) {
            mKeyboardsContainer.setLayoutParams(mBeforeDictationLayout);
            mBeforeDictationLayout = null;
        }
        mSuggestionsContainer.setVisibility(mBeforeDictationSuggestions);
        mSuggestionsBg.setVisibility(mBeforeDictationBackground);
        mSelector.setVisibility(View.VISIBLE);
    }

    /**
     * Switch to next keyboard (looped).
     * {@link KeyboardManager KeyboardManager} is the source behind all keyboard implementations
     */
    public void switchToNextKeyboard() {
        KeyboardData nextKeyboard = mKeyboardManager.next();
        Keyboard currentKeyboard = mMainKeyboardView.getKeyboard();

        if (currentKeyboard != null &&
                currentKeyboard.equals(nextKeyboard.abcKeyboard)) { // one keyboard in the list
            // Prompt user to select layout.
            Helpers.startActivity(mContext, KbLayoutActivity.class);
            mContext.hideIme();
        } else {
            mInitialMainKeyboard = nextKeyboard.abcKeyboard;
            mAbcKeyboard = nextKeyboard.abcKeyboard;
            mMainKeyboardView.setKeyboard(nextKeyboard.abcKeyboard);

            mSymKeyboard = nextKeyboard.symKeyboard;
            mNumKeyboard = nextKeyboard.numKeyboard;
        }
    }

    public void updateAddonKeyboard() {
        KeyboardData keyboard = mKeyboardManager.get();
        mInitialMainKeyboard = keyboard.abcKeyboard;
        mAbcKeyboard = keyboard.abcKeyboard;
        mMainKeyboardView.setKeyboard(keyboard.abcKeyboard);

        mSymKeyboard = keyboard.symKeyboard;
        mNumKeyboard = keyboard.numKeyboard;

        mThemeManager.updateKeyboardTheme();
    }

    public void updateSuggestions(ArrayList<String> suggestions) {
        if (!mSuggestionsEnabled) {
            clearSuggestions();
            return;
        }
        int oldCount = mSuggestions.getChildCount();
        int newCount = suggestions.size();
        if (newCount < oldCount) {
            mSuggestions.removeViews(newCount, oldCount - newCount);
        } else if (newCount > oldCount) {
            while (oldCount < newCount) {
                View suggestion = mContext.getLayoutInflater().inflate(R.layout.candidate, null);
                mSuggestions.addView(suggestion);
                ++oldCount;
            }
        }

        for (oldCount = 0; oldCount < newCount; ++oldCount) {
            Button suggestion = mSuggestions.getChildAt(oldCount).findViewById(R.id.text);
            suggestion.setText(suggestions.get(oldCount));
            suggestion.setContentDescription(suggestions.get(oldCount));
        }

        if (getCurrFocus().type == KeyFocus.TYPE_SUGGESTION) {
            resetFocusCursor();
        }

        mThemeManager.updateSuggestionsTheme();
    }

    public void clearInputPreview() {
        mInputPreview.setText("");
    }

    public void refreshInputPreview() {
        // Recheck the current editor before touching its InputConnection.
        EditorInfo info = mContext.getCurrentInputEditorInfo();
        if (!mInputPreviewEnabled || info == null ||
                !EditorPreviewPolicy.allowsPreview(info.inputType, info.imeOptions,
                        info.fieldName, info.hintText, info.label)) {
            clearInputPreview();
            return;
        }
        InputConnection connection = mContext.getCurrentInputConnection();
        if (connection == null) { clearInputPreview(); return; }
        try {
            CharSequence before = connection.getTextBeforeCursor(EditorPreviewPolicy.BEFORE_LIMIT, 0);
            CharSequence after = connection.getTextAfterCursor(EditorPreviewPolicy.AFTER_LIMIT, 0);
            String value = EditorPreviewPolicy.preview(before, after);
            int cursor=EditorPreviewPolicy.previewCursorIndex(before);
            if (!PreviewCaretSpan.matches(mInputPreview.getText(), value, cursor)) {
                mInputPreview.setText(PreviewCaretSpan.render(value, cursor,
                        mInputPreview.getResources().getDisplayMetrics().density));
            }
        } catch (RuntimeException ignored) {
            clearInputPreview();
        }
    }

    public void onLangKeyClick() {
        switchToNextKeyboard();
    }

    private boolean mSelecting;

    public boolean isSelectionOpen() { return mSelecting; }

    public void startSelection() {
        if (mSelecting || isVoiceVisible() || isClipboardPanelOpen()) return;
        if (!mContext.beginTextSelection()) {
            android.widget.Toast.makeText(mContext, R.string.select_unavailable, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        mSelecting = true;
        android.widget.Toast.makeText(mContext, R.string.clipboard_select_copy_instructions, android.widget.Toast.LENGTH_LONG).show();
    }

    public boolean handleSelectionKeyDown(int code) {
        if (!mSelecting) return false;
        if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (!mContext.extendTextSelection(code == android.view.KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1)) {
                // Leave the existing selection untouched; key-up remains in this mode until OK/Back.
                android.widget.Toast.makeText(mContext, R.string.select_unavailable, android.widget.Toast.LENGTH_SHORT).show();
            }
        }
        return true;
    }

    public boolean handleSelectionKeyUp(int code) {
        if (!mSelecting) return false;
        if (code == android.view.KeyEvent.KEYCODE_BACK || code == android.view.KeyEvent.KEYCODE_ESCAPE) {
            closeSelection(true);
        } else if (code == android.view.KeyEvent.KEYCODE_DPAD_CENTER || code == android.view.KeyEvent.KEYCODE_ENTER) {
            int message=mContext.copySelectionOnConfirm();
            if(message==R.string.clipboard_copied||message==R.string.clipboard_copied_without_history)
                closeSelection(false);
            android.widget.Toast.makeText(mContext,message,android.widget.Toast.LENGTH_SHORT).show();
        }
        return true;
    }

    private void focusCopyButton() {
        if (mCopyButton.getVisibility() == View.VISIBLE) {
            offsetRect(mRect, mCopyButton);
            configureFocus(mTempKeyInfo, mRect, 0, KeyFocus.TYPE_COPY);
            setKbFocus(mTempKeyInfo, true, false);
        }
    }

    public void closeSelection(boolean cancel) {
        if (!mSelecting) return;
        mSelecting = false;
        mContext.endTextSelection(cancel);
    }

    public void onCopyClick() {
        int message=mContext.copySelectedText();
        android.widget.Toast.makeText(mContext, message, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void openClipboardPanel() {
        if (mClipboardPanel != null) return;
        if (!mContext.isClipboardPanelAllowed() || mContext.clipboardHistory() == null) {
            android.widget.Toast.makeText(mContext, R.string.clipboard_unavailable, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        // Import only the current, explicitly tagged TV Bridge user copy on this
        // explicit history opening. Never observe or collect the system clipboard in background.
        TvBridgeClipboardImport.onHistoryOpen(mContext);
        // root_ime is WRAP_CONTENT. A MATCH_PARENT-height child aligned to both
        // edges expands it to the entire IME window and can remove editor focus.
        // Capture the already measured ordinary keyboard's inner height instead.
        final int panelHeight = ClipboardPanelLayout.panelHeight(mRootView.getHeight(),
                mRootView.getPaddingTop(), mRootView.getPaddingBottom());
        if (panelHeight <= 0) {
            android.widget.Toast.makeText(mContext, R.string.clipboard_unavailable, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        dismissMiniKeyboard();
        mClipboardPanel = new ClipboardPanel(mContext, mContext.clipboardHistory(), this::closeClipboardPanel,
                panelHeight, mRootView.getWidth());
        RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, panelHeight);
        params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        mRootView.addView(mClipboardPanel, params);
        mClipboardPanel.bringToFront();
        mSelector.setVisibility(View.INVISIBLE);
        Log.i(TAG, "clipboard history opened, generation=" + mContext.editorGeneration());
    }

    public boolean isClipboardPanelOpen() {
        return mClipboardPanel != null;
    }

    public boolean handleClipboardPanelKeyUp(int keyCode) {
        return mClipboardPanel != null && mClipboardPanel.onRemoteKeyUp(keyCode);
    }

    public void closeClipboardPanel() {
        if (mClipboardPanel != null) {
            // Log method names only, never clipboard contents or editor text.
            StackTraceElement[] trace = new Throwable().getStackTrace();
            String caller = trace.length > 1 ? trace[1].getMethodName() : "unknown";
            String parent = trace.length > 2 ? trace[2].getMethodName() : "unknown";
            Log.i(TAG, "clipboard history closed, caller=" + caller + ", parent=" + parent
                    + ", generation=" + mContext.editorGeneration());
            mRootView.removeView(mClipboardPanel);
            mClipboardPanel = null;
            mSelector.setVisibility(View.VISIBLE);
        }
    }

    public void onClipboardClick(InputListener listener) {
        mContext.pasteClipboard(listener);
    }

    public interface DismissListener {
        void onDismiss(boolean fromVoice);
    }

    public static class KeyFocus {
        public static final int TYPE_ACTION = 2;
        public static final int TYPE_COPY = 4;
        public static final int TYPE_INVALID = -1;
        public static final int TYPE_MAIN = 0;
        public static final int TYPE_SUGGESTION = 3;
        public static final int TYPE_VOICE = 1;
        int code;
        int index;
        CharSequence label;
        final Rect rect = new Rect();
        int type = TYPE_INVALID;

        @Override
        public boolean equals(Object obj) {
            if (this != obj) {
                if (obj == null || this.getClass() != obj.getClass()) {
                    return false;
                }

                KeyFocus focus = (KeyFocus) obj;

                if (this.code != focus.code) {
                    return false;
                }

                if (this.index != focus.index) {
                    return false;
                }

                if (this.type != focus.type) {
                    return false;
                }

                // equality must be commutative
                if (this.label == null && focus.label != null) {
                    return false;
                }

                if (this.label != null && !this.label.equals(focus.label)) {
                    return false;
                }

                if (!this.rect.equals(focus.rect)) {
                    return false;
                }
            }

            return true;
        }

        @Override
        public int hashCode() {
            int hash = this.rect.hashCode();
            int index = this.index;
            int type = this.type;
            int code = this.code;
            int salt;
            if (this.label != null) {
                salt = this.label.hashCode();
            } else {
                salt = 0;
            }

            return (((hash * 31 + index) * 31 + type) * 31 + code) * 31 + salt;
        }

        public void set(KeyFocus focus) {
            this.index = focus.index;
            this.type = focus.type;
            this.code = focus.code;
            this.label = focus.label;
            this.rect.set(focus.rect);
        }

        @Override
        public String toString() {
            return "[type: " + this.type + ", index: " + this.index + ", code: " + this.code + ", label: " + this.label + ", rect: " + this.rect + "]";
        }
    }

    private class ScaleAnimation extends Animation {
        private float mEndHeight;
        private float mEndWidth;
        private float mEndX;
        private float mEndY;
        private final ViewGroup.LayoutParams mParams;
        private float mStartHeight;
        private float mStartWidth;
        private float mStartX;
        private float mStartY;
        private final View mView;

        public ScaleAnimation(FrameLayout view) {
            mView = view;
            mParams = view.getLayoutParams();
            setDuration(MOVEMENT_ANIMATION_DURATION);
            setInterpolator(sMovementInterpolator);
        }

        @Override
        protected void applyTransformation(float interpolatedTime, Transformation transformation) {
            if (interpolatedTime == 0.0F) {
                mStartX = mView.getX();
                mStartY = mView.getY();
                mStartWidth = (float) mParams.width;
                mStartHeight = (float) mParams.height;
            } else {
                setValues((mEndX - mStartX) * interpolatedTime + mStartX,
                            (mEndY - mStartY) * interpolatedTime + mStartY,
                            (float) ((int) ((mEndWidth - mStartWidth) * interpolatedTime + mStartWidth)),
                            (float) ((int) ((mEndHeight - mStartHeight) * interpolatedTime + mStartHeight)));
            }
        }

        public void setAnimationBounds(float x, float y, float width, float height) {
            mEndX = x;
            mEndY = y;
            mEndWidth = width;
            mEndHeight = height;
        }

        public void setValues(float x, float y, float width, float height) {
            mView.setX(x);
            mView.setY(y);
            mParams.width = (int) width;
            mParams.height = (int) height;
            mView.setLayoutParams(mParams);
            mView.requestLayout();
        }
    }

    public interface VoiceListener {
        void onVoiceResult(String result);
    }

}
