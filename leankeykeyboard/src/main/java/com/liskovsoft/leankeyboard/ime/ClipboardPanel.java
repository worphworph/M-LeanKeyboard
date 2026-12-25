package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.liskovsoft.leankeyboard.addons.theme.KeyboardThemePalette;
import com.liskovsoft.leankeyboard.addons.theme.ThemeManager;
import com.liskovsoft.leankeykeyboard.R;
import java.util.List;

/** Modal local history overlay. DPAD events are routed by the keyboard controller. */
final class ClipboardPanel extends LinearLayout {
    private final ClipboardGridNavigation navigation;
    private final KeyboardThemePalette palette;
    private static final float TILE_TEXT_SIZE_SP=13f, ACTION_TEXT_SIZE_SP=15f;
    private final int panelHeight;
    private final ClipboardHistory history;
    private final LeanbackImeService service;
    private final Runnable close;
    private final long editorGeneration;
    private int confirmAction;
    private boolean confirmClear;

    ClipboardPanel(LeanbackImeService service, ClipboardHistory history, Runnable close, int panelHeight, int panelWidth) {
        super(service);
        this.service = service;
        this.history = history;
        this.close = close;
        this.editorGeneration = service.editorGeneration();
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(dp(8), dp(2), dp(8), dp(2));
        this.panelHeight = panelHeight;
        int chrome = dp(24) + getPaddingTop() + getPaddingBottom();
        navigation = new ClipboardGridNavigation(
                ClipboardPanelLayout.gridColumns(panelWidth - getPaddingLeft() - getPaddingRight(), dp(144)),
                ClipboardPanelLayout.gridRows(panelHeight, chrome, dp(64)));
        // Theme is resolved once per opening, from the same palette as the active keyboard.
        palette = ThemeManager.currentPalette(service);
        setBackgroundColor(palette.keyboardBackground);
        setClickable(true);
        render();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView text(CharSequence label,float size,boolean focused) {
        return text(label,size,focused,false,0);
    }

    private TextView text(CharSequence label,float size,boolean focused,boolean header,int action) {
        TextView view=new TextView(getContext());
        view.setText(label);
        view.setTextSize(size);
        view.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        view.setTextColor(palette.keyText);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        applySurface(view,focused,header,action);
        // Native nine-patch background has its own padding; keep clipboard geometry explicit.
        view.setPadding(dp(10),0,dp(10),0);
        return view;
    }

    private void applySurface(TextView view,boolean focused,boolean header,int action) {
        android.graphics.drawable.GradientDrawable base=new android.graphics.drawable.GradientDrawable();
        base.setColor(header?palette.headerBackground():palette.cardBackground());
        base.setCornerRadius(dp(5));
        base.setStroke(dp(1),focused?(header?palette.headerFocusedStroke(action):palette.focusedStroke())
                :(header?palette.headerStroke():palette.cardStroke()));
        if(focused){
            // The exact same nine-patch selector used by the native keyboard. No blended grey fill.
            android.graphics.drawable.Drawable selector=androidx.core.content.ContextCompat.getDrawable(getContext(),R.drawable.key_selector);
            if(selector!=null){
                view.setBackground(new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[]{base,selector.mutate()}));
                return;
            }
        }
        view.setBackground(base);
    }

    private void row(CharSequence value,boolean focused) {
        LayoutParams params=new LayoutParams(LayoutParams.MATCH_PARENT,0,1);
        params.setMargins(0,dp(2),0,dp(2));
        addView(text(value,ACTION_TEXT_SIZE_SP,focused),params);
    }

    private List<ClipboardHistory.Entry> orderedEntries() {
        List<ClipboardHistory.Entry> entries = new java.util.ArrayList<>(history.snapshot());
        java.util.Collections.sort(entries, (a, b) -> Boolean.compare(b.pinned, a.pinned));
        return entries;
    }

    private void render() {
        removeAllViews();
        List<ClipboardHistory.Entry> entries = orderedEntries();
        navigation.sync(entries.size());
        int selected = navigation.selected();
        int first = navigation.pageStart();
        int end = Math.min(entries.size(), first + navigation.pageSize());
        String range = entries.isEmpty() ? "  •  0" : "  •  " + (first + 1) + "–" + end + "/" + entries.size();
        if (confirmClear) {
            row(getResources().getString(R.string.clipboard_confirm_clear), false);
            row(getResources().getString(confirmAction == 0 ? R.string.clipboard_cancel : R.string.clipboard_clear_all), true);
            row("←   →     OK", false);
            return;
        }
        // The action strip is the first child; no extra row or change to modal height.
        int[] labels={R.string.clipboard_paste,
                !entries.isEmpty()&&entries.get(selected).pinned?R.string.clipboard_unpin:R.string.clipboard_pin,
                R.string.clipboard_delete,R.string.clipboard_clear_unpinned,
                R.string.clipboard_clear_all,R.string.clipboard_copy,R.string.clipboard_edit,R.string.clipboard_close};
        boolean actionsFocused=navigation.inActions();
        int action=actionsFocused?navigation.action():0;
        String headerLabel=actionsFocused
                ?"‹   "+getResources().getString(labels[action])+"   ›     OK    ↓"
                :"OK  •  "+getResources().getString(R.string.clipboard_paste)+"       ↑  •  ⋯";
        if(actionsFocused&&first>0)headerLabel+="    ↑ "+Math.max(1,first-navigation.pageSize()+1)+"–"+first;
        else if(!actionsFocused&&end<entries.size())headerLabel+="    ↓ "+(end+1)+"–"+
                Math.min(entries.size(),end+navigation.pageSize());
        String headerPrefix=getResources().getString(R.string.clipboard_title)+range+"     ·     ";
        android.text.SpannableString headerText=new android.text.SpannableString(headerPrefix+headerLabel);
        if(action==0||action==5||action==6){
            String actionLabel=getResources().getString(labels[action]);
            int labelStart=headerLabel.indexOf(actionLabel);
            if(labelStart>=0)headerText.setSpan(
                    new android.text.style.ForegroundColorSpan(palette.headerActionText(action,actionsFocused)),
                    headerPrefix.length()+labelStart,headerPrefix.length()+labelStart+actionLabel.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView header=text(headerText,ACTION_TEXT_SIZE_SP,actionsFocused,true,action);
        header.setGravity(Gravity.CENTER);header.setIncludeFontPadding(false);
        addView(header,new LayoutParams(LayoutParams.MATCH_PARENT,dp(24)));

        if (entries.isEmpty()) {
            TextView empty = text(getResources().getString(R.string.clipboard_empty), ACTION_TEXT_SIZE_SP, false);
            empty.setGravity(Gravity.CENTER);
            empty.setBackgroundColor(Color.TRANSPARENT);
            addView(empty, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
        } else {
            int tileHeight = (panelHeight - dp(24) - getPaddingTop() - getPaddingBottom()) /
                    navigation.rows - dp(4);
            for (int r = 0; r < navigation.rows; r++) {
                LinearLayout line = new LinearLayout(getContext());
                line.setOrientation(HORIZONTAL);
                addView(line, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1));
                for (int col = 0; col < navigation.columns; col++) {
                    int index = first + r * navigation.columns + col;
                    LayoutParams params = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1);
                    params.setMargins(dp(3), dp(2), dp(3), dp(2));
                    if (index < entries.size()) {
                        ClipboardHistory.Entry entry = entries.get(index);
                        String preview = entry.text.replace('\r', ' ').replace('\n', ' ');
                        TextView item = text((entry.pinned ? "★  " : "") + (index + 1) + ".  " + preview,
                                TILE_TEXT_SIZE_SP, navigation.tileFocused(index));
                        // Only the active region is highlighted. The selected index is retained
                        // invisibly while the action header has focus, so DOWN returns to it.
                        item.setSingleLine(false);
                        item.setGravity(Gravity.TOP | Gravity.LEFT);
                        item.setIncludeFontPadding(false);
                        item.setPadding(dp(7), dp(4), dp(7), dp(4));
                        int lineHeight = Math.max(1, item.getPaint().getFontMetricsInt(null));
                        item.setMaxLines(Math.max(1, Math.min(4, (tileHeight - dp(8)) / lineHeight)));
                        item.setEllipsize(TextUtils.TruncateAt.END);
                        line.addView(item, params);
                    } else {
                        line.addView(new android.view.View(getContext()), params);
                    }
                }
            }
        }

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
                navigation.focusAction(4);
                render();
            } else close.run();
            return true;
        }
        boolean enter = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        if (enter) android.util.Log.i("ClipboardPanel", "clipboard history confirmed action=" + navigation.action());
        if (confirmClear) {
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) confirmAction = 1 - confirmAction;
            else if (enter) {
                if (confirmAction == 1) history.clear(true);
                confirmClear = false;
                navigation.focusAction(4);
            }
            render();
            return true;
        }
        List<ClipboardHistory.Entry> entries = orderedEntries();
        navigation.sync(entries.size());
        int action = navigation.action();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: navigation.vertical(-1, entries.size()); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: navigation.vertical(1, entries.size()); break;
            case KeyEvent.KEYCODE_DPAD_LEFT: navigation.horizontal(-1, entries.size()); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: navigation.horizontal(1, entries.size()); break;
            default:
                if (!enter) return true;
                if (action == 7 || entries.isEmpty()) {
                    close.run();
                    return true;
                }
                ClipboardHistory.Entry entry = entries.get(navigation.selected());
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
                } else if (action == 1) {
                    history.togglePin(entry.text);
                    List<ClipboardHistory.Entry> ordered = orderedEntries();
                    for (int n = 0; n < ordered.size(); n++) {
                        if (entry.text.equals(ordered.get(n).text)) { navigation.select(n, ordered.size()); break; }
                    }
                }
                else if (action == 2) history.remove(entry.text);
                else if (action == 3) { history.clear(false); navigation.focusGrid(history.snapshot().size()); }
                else if (action == 4) { confirmClear = true; confirmAction = 0; }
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
