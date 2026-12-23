package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.liskovsoft.leankeykeyboard.R;
import java.util.List;

/** Modal local history overlay. DPAD events are routed by the keyboard controller. */
final class ClipboardPanel extends LinearLayout {
    private static final int COLUMNS = 3;
    private static final int VISIBLE_ROWS = 2;
    private final ClipboardHistory history;
    private final LeanbackImeService service;
    private final Runnable close;
    private final long editorGeneration;
    private int selected;
    private int action;
    private boolean confirmClear;

    ClipboardPanel(LeanbackImeService service, ClipboardHistory history, Runnable close) {
        super(service);
        this.service = service;
        this.history = history;
        this.close = close;
        this.editorGeneration = service.editorGeneration();
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(dp(8), dp(2), dp(8), dp(2));
        setBackgroundColor(ContextCompat.getColor(service, R.color.keyboard_background));
        setClickable(true);
        render();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(CharSequence label, float size, boolean focused) {
        TextView view = new TextView(getContext());
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(ContextCompat.getColor(getContext(), R.color.key_text_default));
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setPadding(dp(10), 0, dp(10), 0);
        android.graphics.drawable.GradientDrawable background = new android.graphics.drawable.GradientDrawable();
        background.setColor(focused ? ContextCompat.getColor(getContext(), R.color.ime_selector_focus_color) : 0xff26323b);
        background.setCornerRadius(dp(5));
        if (focused) background.setStroke(dp(1), 0xffb4c8d2);
        view.setBackground(background);
        return view;
    }

    private void row(CharSequence value, boolean focused) {
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1);
        params.setMargins(0, dp(2), 0, dp(2));
        addView(text(value, 15, focused), params);
    }

    private List<ClipboardHistory.Entry> orderedEntries() {
        List<ClipboardHistory.Entry> entries = new java.util.ArrayList<>(history.snapshot());
        java.util.Collections.sort(entries, (a, b) -> Boolean.compare(b.pinned, a.pinned));
        return entries;
    }

    private void render() {
        removeAllViews();
        List<ClipboardHistory.Entry> entries = orderedEntries();
        selected = Math.max(0, Math.min(selected, entries.size() - 1));
        TextView title = text(getResources().getString(R.string.clipboard_title) + "  •  " + entries.size(), 15, false);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setBackgroundColor(Color.TRANSPARENT);
        title.setIncludeFontPadding(false);
        addView(title, new LayoutParams(LayoutParams.MATCH_PARENT, dp(22)));
        if (confirmClear) {
            row(getResources().getString(R.string.clipboard_confirm_clear), false);
            row(getResources().getString(action == 0 ? R.string.clipboard_cancel : R.string.clipboard_clear_all), true);
            row("←   →     OK", false);
            return;
        }
        if (entries.isEmpty()) {
            TextView empty = text(getResources().getString(R.string.clipboard_empty), 15, false);
            empty.setGravity(Gravity.CENTER);
            empty.setBackgroundColor(Color.TRANSPARENT);
            addView(empty, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
            action = 7;
        } else {
            int start = ClipboardGridWindow.firstVisible(selected, entries.size(), COLUMNS, VISIBLE_ROWS);
            for (int r = 0; r < VISIBLE_ROWS; r++) {
                LinearLayout gridRow = new LinearLayout(getContext());
                gridRow.setOrientation(HORIZONTAL);
                addView(gridRow, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
                for (int col = 0; col < COLUMNS; col++) {
                    int index = start + r * COLUMNS + col;
                    LayoutParams tileParams = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
                    tileParams.setMargins(dp(3), dp(3), dp(3), dp(3));
                    if (index >= entries.size()) {
                        gridRow.addView(new android.view.View(getContext()), tileParams);
                        continue;
                    }
                    ClipboardHistory.Entry entry = entries.get(index);
                    String preview = entry.text.replace("\r\n", "\n").replace('\r', '\n');
                    TextView tile = text((entry.pinned ? "★  " : "") + (index + 1) + ".  " + preview, 14, index == selected);
                    tile.setSingleLine(false);
                    tile.setMaxLines(3);
                    tile.setEllipsize(TextUtils.TruncateAt.END);
                    tile.setGravity(Gravity.TOP | Gravity.START);
                    tile.setPadding(dp(8), dp(4), dp(8), dp(3));
                    tile.setIncludeFontPadding(false);
                    gridRow.addView(tile, tileParams);
                }
            }
        }
        int[] labels = {R.string.clipboard_paste,
                !entries.isEmpty() && entries.get(selected).pinned ? R.string.clipboard_unpin : R.string.clipboard_pin,
                R.string.clipboard_delete, R.string.clipboard_clear_unpinned,
                R.string.clipboard_clear_all, R.string.clipboard_copy, R.string.clipboard_edit, R.string.clipboard_close};
        TextView footer = text("‹   " + getResources().getString(labels[action]) + "   ›     OK", 15, true);
        footer.setGravity(Gravity.CENTER);
        footer.setIncludeFontPadding(false);
        addView(footer, new LayoutParams(LayoutParams.MATCH_PARENT, dp(24)));
    }

    boolean onRemoteKeyUp(int code) {
        if (editorGeneration != service.editorGeneration() || !service.isClipboardPanelAllowed()) {
            android.util.Log.i("ClipboardPanel", "clipboard history close: editor changed or not allowed");
            close.run();
            return true;
        }
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
            if (confirmClear) {
                confirmClear = false;
                action = 4;
                render();
            } else close.run();
            return true;
        }
        boolean enter = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        if (enter) android.util.Log.i("ClipboardPanel", "clipboard history confirmed action=" + action);
        if (confirmClear) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) action = 1 - action;
            else if (enter) {
                if (action == 1) history.clear(true);
                confirmClear = false;
                action = 0;
            }
            render();
            return true;
        }
        List<ClipboardHistory.Entry> entries = orderedEntries();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: selected--; action = 0; break;
            case KeyEvent.KEYCODE_DPAD_DOWN: selected++; action = 0; break;
            case KeyEvent.KEYCODE_DPAD_LEFT: action = (action + 7) % 8; break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: action = (action + 1) % 8; break;
            default:
                if (!enter) return true;
                if (action == 7 || entries.isEmpty()) {
                    close.run();
                    return true;
                }
                ClipboardHistory.Entry entry = entries.get(Math.max(0, Math.min(selected, entries.size() - 1)));
                if (action == 0) {
                    // Commit against the active editor before disposing the overlay.
                    if (service.isClipboardHistoryAllowed()) {
                        if (service.pasteHistoryText(editorGeneration, entry.text)) close.run();
                        else android.widget.Toast.makeText(service, R.string.clipboard_paste_failed, android.widget.Toast.LENGTH_LONG).show();
                    } else {
                        if (service.copyHistoryText(entry.text)) {
                            close.run();
                            android.widget.Toast.makeText(service, R.string.clipboard_manual_paste, android.widget.Toast.LENGTH_LONG).show();
                        } else android.widget.Toast.makeText(service, R.string.clipboard_paste_failed, android.widget.Toast.LENGTH_LONG).show();
                    }
                    return true;
                } else if (action == 1) history.togglePin(entry.text);
                else if (action == 2) history.remove(entry.text);
                else if (action == 3) { history.clear(false); action = 0; }
                else if (action == 4) { confirmClear = true; action = 0; }
                else if (action == 5) { service.copyHistoryText(entry.text); close.run();return true; }
                else if (action == 6) {
                    android.content.Intent i=new android.content.Intent(service,ClipboardEditActivity.class).putExtra("entry",entry.text);
                    i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    close.run();service.startActivity(i);return true;
                }
        }
        render();
        return true;
    }
}
