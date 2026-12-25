package com.liskovsoft.leankeyboard.addons.theme;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import androidx.core.content.ContextCompat;
import com.liskovsoft.leankeyboard.ime.LeanbackKeyboardView;
import com.liskovsoft.leankeyboard.utils.LeanKeyPreferences;
import com.liskovsoft.leankeykeyboard.R;

public class ThemeManager {
    private static final String TAG = ThemeManager.class.getSimpleName();
    private final Context mContext;
    private final RelativeLayout mRootView;
    private final LeanKeyPreferences mPrefs;

    public ThemeManager(Context context, RelativeLayout rootView) {
        mContext = context;
        mRootView = rootView;
        mPrefs = LeanKeyPreferences.instance(mContext);
    }

    /** Resolve the same active preference and semantic resource colors for every keyboard surface. */
    public static KeyboardThemePalette currentPalette(Context context) {
        String themeId = LeanKeyPreferences.instance(context).getCurrentTheme();
        String suffix = "";
        if (!LeanKeyPreferences.THEME_DEFAULT.equals(themeId)) {
            for (String row : context.getResources().getStringArray(R.array.keyboard_themes)) {
                String[] parts = row.split("\\|", 2);
                if (parts.length == 2 && themeId.equals(parts[1])) {
                    suffix = "_" + themeId.toLowerCase(java.util.Locale.ROOT);
                    break;
                }
            }
        }
        return new KeyboardThemePalette(
                color(context, "keyboard_background", suffix, R.color.keyboard_background),
                color(context, "candidate_background", suffix, R.color.candidate_background),
                color(context, "enter_key_font_color", suffix, R.color.enter_key_font_color),
                color(context, "key_text_default", suffix, R.color.key_text_default),
                color(context, "candidate_font_color", suffix, R.color.candidate_font_color),
                // copy_text keeps the original XML Enter color, not the theme-specific Enter override.
                ContextCompat.getColor(context, R.color.enter_key_font_color),
                ContextCompat.getColor(context, R.color.ime_selector_color),
                ContextCompat.getColor(context, R.color.ime_selector_focus_color));
    }

    private static int color(Context context, String base, String suffix, int fallback) {
        int resource = suffix.isEmpty() ? fallback : context.getResources()
                .getIdentifier(base + suffix, "color", context.getPackageName());
        return ContextCompat.getColor(context, resource == 0 ? fallback : resource);
    }

    public void updateKeyboardTheme() {
        KeyboardThemePalette palette = currentPalette(mContext);
        applyKeyboardColors(palette.keyboardBackground, palette.candidateBackground, palette.enterText, palette.keyText);
        if (LeanKeyPreferences.THEME_DEFAULT.equals(mPrefs.getCurrentTheme())) {
            applyShiftDrawable(-1);
        } else {
            applyForTheme((String themeId) -> {
                int shiftLockOnResId = mContext.getResources().getIdentifier(
                        "ic_ime_shift_lock_on_" + themeId.toLowerCase(java.util.Locale.ROOT),
                        "drawable", mContext.getPackageName());
                applyShiftDrawable(shiftLockOnResId);
            });
        }
    }

    public void updateSuggestionsTheme() {
        applySuggestionsColors(currentPalette(mContext).candidateText);
    }

    private void applyKeyboardColors(
            int keyboardBackground,
            int candidateBackground,
            int enterFontColor,
            int keyTextColor) {

        RelativeLayout rootLayout = mRootView.findViewById(R.id.root_ime);

        if (rootLayout != null) {
            rootLayout.setBackgroundColor(keyboardBackground);
        }

        View candidateLayout = mRootView.findViewById(R.id.candidate_background);

        if (candidateLayout != null) {
            candidateLayout.setBackgroundColor(candidateBackground);
        }

        Button enterButton = mRootView.findViewById(R.id.enter);

        if (enterButton != null) {
            enterButton.setTextColor(enterFontColor);
        }

        LeanbackKeyboardView keyboardView = mRootView.findViewById(R.id.main_keyboard);

        if (keyboardView != null) {
            keyboardView.setKeyTextColor(keyTextColor);
        }
    }

    private void applySuggestionsColors(int candidateFontColor) {
        android.widget.TextView preview = mRootView.findViewById(R.id.input_preview);
        if (preview != null) preview.setTextColor(candidateFontColor);
        LinearLayout suggestions = mRootView.findViewById(R.id.suggestions);

        if (suggestions != null) {
            int childCount = suggestions.getChildCount();

            Log.d(TAG, "Number of suggestions: " + childCount);

            for (int i = 0; i < childCount; i++) {
                View child = suggestions.getChildAt(i);

                Button candidateButton = child.findViewById(R.id.text);

                if (candidateButton != null) {
                    candidateButton.setTextColor(candidateFontColor);
                }
            }
        }
    }

    private void applyShiftDrawable(int resId) {
        LeanbackKeyboardView keyboardView = mRootView.findViewById(R.id.main_keyboard);

        if (keyboardView != null && resId > 0) {
            Drawable drawable = ContextCompat.getDrawable(mContext, resId);

            keyboardView.setCapsLockDrawable(drawable);
        }
    }

    private void applyForTheme(ThemeCallback callback) {
        String currentThemeId = mPrefs.getCurrentTheme();
        Resources resources = mContext.getResources();
        String[] themes = resources.getStringArray(R.array.keyboard_themes);

        for (String theme : themes) {
            String[] split = theme.split("\\|");
            String themeName = split[0];
            String themeId = split[1];

            if (currentThemeId.equals(themeId)) {
                callback.onThemeFound(themeId);

                break;
            }
        }
    }

    private interface ThemeCallback {
        void onThemeFound(String themeId);
    }
}
