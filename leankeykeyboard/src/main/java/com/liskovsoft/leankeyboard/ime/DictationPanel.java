package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.liskovsoft.leankeykeyboard.R;
import java.util.Locale;

/** Compact dictation preview and controls, above the original keyboard. */
final class DictationPanel extends LinearLayout implements DictationSession.Listener {
    private final LeanbackImeService service;
    private final long editorGeneration;
    private final Runnable close;
    private final SharedPreferences prefs;
    private final DictationSession session;
    private final TextView status;
    private final TextView preview;
    private final LevelView meter;
    private final TextView[] controls = new TextView[4];
    private int selected;
    private boolean disposed;

    DictationPanel(LeanbackImeService service, Runnable close) {
        super(service);
        this.service = service;
        this.close = close;
        editorGeneration = service.editorGeneration();
        prefs = service.getSharedPreferences("dictation", Context.MODE_PRIVATE);
        String fallback = "pl".equals(Locale.getDefault().getLanguage()) ? "pl-PL" : "en-GB";
        String language = prefs.getString("language", fallback);
        session = new DictationSession(service, "pl-PL".equals(language) ? "pl-PL" : "en-GB", this);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(dp(18), dp(2), dp(18), dp(2));
        setBackgroundColor(ContextCompat.getColor(service, R.color.keyboard_background));
        setClickable(true);

        LinearLayout header = new LinearLayout(service);
        header.setGravity(Gravity.CENTER_VERTICAL);
        status = text("", 14);
        status.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(status, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        meter = new LevelView(service);
        header.addView(meter, new LayoutParams(dp(76), LayoutParams.MATCH_PARENT));
        addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, dp(22)));

        preview = text("", 15);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setMaxLines(2);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        addView(preview, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout footer = new LinearLayout(service);
        for (int i = 0; i < controls.length; i++) {
            final int index = i;
            controls[i] = text("", 14);
            controls[i].setGravity(Gravity.CENTER);
            controls[i].setSingleLine(true);
            controls[i].setOnClickListener(v -> {
                selected = index;
                activate();
            });
            footer.addView(controls[i], new LayoutParams(0, LayoutParams.MATCH_PARENT, 1));
        }
        addView(footer, new LayoutParams(LayoutParams.MATCH_PARENT, dp(29)));
        changed();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(ContextCompat.getColor(getContext(), R.color.key_text_default));
        return view;
    }

    void start() { session.start(); }

    private String tr(int res) { return getResources().getString(res); }

    private boolean running() { return session.state() == DictationSession.State.RECORDING; }
    private boolean busy() {
        return session.state() == DictationSession.State.PAUSING || session.state() == DictationSession.State.FINALIZING;
    }

    @Override public void changed() {
        if (disposed) return;
        int label;
        switch (session.state()) {
            case RECORDING: label = R.string.dictation_recording; break;
            case PAUSING:
            case FINALIZING: label = R.string.dictation_finishing; break;
            case PAUSED: label = R.string.dictation_paused; break;
            case ERROR: label = R.string.dictation_error; break;
            default: label = R.string.dictation_ready;
        }
        String stateLabel = tr(label);
        if (session.state() == DictationSession.State.ERROR) stateLabel += " (" + session.error() + ")";
        else if (session.partialRetained() && !running() && !busy()) stateLabel = tr(R.string.dictation_partial);
        status.setText(stateLabel);
        String draft = session.text();
        String visibleDraft = draft.length() > 320 ? "… " + draft.substring(draft.offsetByCodePoints(draft.length(), -Math.min(320, draft.codePointCount(0, draft.length())))) : draft;
        preview.setText(draft.isEmpty() ? tr(R.string.dictation_hint) : visibleDraft);
        controls[0].setText(tr(running() ? R.string.dictation_pause : R.string.dictation_start));
        controls[1].setText(tr(R.string.dictation_insert));
        controls[2].setText(tr(R.string.dictation_language) + " " + ("pl-PL".equals(session.language()) ? "PL" : "EN"));
        controls[3].setText(tr(R.string.dictation_cancel));
        for (int i = 0; i < controls.length; i++) {
            controls[i].setBackgroundColor(i == selected ? ContextCompat.getColor(getContext(), R.color.ime_selector_focus_color) : android.graphics.Color.TRANSPARENT);
            boolean enabled = i == 3 || (!busy() && (i != 2 || !running()));
            controls[i].setAlpha(enabled ? 1f : .45f);
        }
        meter.setActive(running());
    }

    @Override public void level(float rms) {
        if (!disposed) meter.level(rms);
    }

    @Override public boolean insert(String text) {
        if (disposed || !service.insertDictationText(editorGeneration, text)) return false;
        close.run();
        return true;
    }

    private void activate() {
        if (disposed || service.editorGeneration() != editorGeneration || !service.canDictate()) {
            close.run();
            return;
        }
        if (selected == 3) { close.run(); return; }
        if (busy()) return;
        switch (selected) {
            case 0:
                if (running()) session.pause();
                else session.start();
                break;
            case 1: session.insert(); break;
            case 2:
                if (!running()) {
                    session.switchLanguage();
                    prefs.edit().putString("language", session.language()).apply();
                }
                break;
        }
    }

    boolean onRemoteKeyUp(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE: close.run(); break;
            case KeyEvent.KEYCODE_DPAD_LEFT: selected = (selected + controls.length - 1) % controls.length; changed(); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: selected = (selected + 1) % controls.length; changed(); break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER: activate(); break;
        }
        return true;
    }

    void dispose() {
        if (disposed) return;
        disposed = true;
        session.close();
        meter.setActive(false);
    }

    /** Only actual recognizer RMS samples drive this short level history. */
    private static final class LevelView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] levels = new float[13];
        private boolean active;
        LevelView(Context context) {
            super(context);
            paint.setColor(ContextCompat.getColor(context, R.color.candidate_font_color));
            paint.setStrokeCap(Paint.Cap.ROUND);
        }
        void setActive(boolean value) {
            if (active == value) return;
            active = value;
            if (!active) java.util.Arrays.fill(levels, 0);
            invalidate();
        }
        void level(float rms) {
            if (!active) return;
            System.arraycopy(levels, 1, levels, 0, levels.length - 1);
            levels[levels.length - 1] = Math.max(0f, Math.min(1f, rms / 12f));
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!active) return;
            float pitch = getWidth() / (float) levels.length;
            paint.setStrokeWidth(Math.max(1f, pitch * .45f));
            float center = getHeight() / 2f;
            for (int i = 0; i < levels.length; i++) {
                float amplitude = Math.max(1f, levels[i] * center * .8f);
                float x = pitch * (i + .5f);
                canvas.drawLine(x, center - amplitude, x, center + amplitude, paint);
            }
        }
    }
}
