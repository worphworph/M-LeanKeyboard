package com.liskovsoft.leankeyboard.ime;

import android.content.Context;
import android.os.Build;
import android.util.AtomicFile;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Local-only, bounded history of explicit keyboard clipboard operations. */
final class ClipboardHistory {
    static final int MAX_ENTRIES = 30;
    static final int MAX_TEXT_LENGTH = 16384;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static ClipboardHistory instance;
    static synchronized ClipboardHistory get(Context context) {
        if (instance == null) instance = new ClipboardHistory(context.getApplicationContext());
        return instance;
    }
    private final List<Entry> entries = new ArrayList<>();
    private final AtomicFile file;

    static final class Entry {
        final String text;
        final boolean pinned;
        Entry(String text, boolean pinned) {
            this.text = text;
            this.pinned = pinned;
        }
    }

    ClipboardHistory(Context context) {
        // Exclude clipboard contents from Android cloud backup. Older devices use memory only.
        file = Build.VERSION.SDK_INT >= 21
                ? new AtomicFile(new File(context.getNoBackupFilesDir(), "clipboard-history.json"))
                : null;
        if (file != null) {
            try {
                JSONArray saved = new JSONArray(new String(file.readFully(), UTF8));
                for (int i = 0; i < saved.length() && entries.size() < MAX_ENTRIES; i++) {
                    JSONObject item = saved.getJSONObject(i);
                    String value = item.getString("text");
                    if (valid(value) && indexOf(value) < 0) {
                        entries.add(new Entry(value, item.optBoolean("pinned", false)));
                    }
                }
            } catch (Exception ignored) {
                entries.clear();
            }
        }
    }

    static boolean valid(String value) {
        return value != null && !value.isEmpty() && value.length() <= MAX_TEXT_LENGTH;
    }

    synchronized List<Entry> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(entries));
    }

    private int indexOf(String text) {
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).text.equals(text)) return i;
        }
        return -1;
    }

    synchronized boolean record(String text) {
        if (!valid(text)) return false;
        List<Entry> before = new ArrayList<>(entries);
        int index = indexOf(text);
        boolean pinned = false;
        if (index >= 0) {
            pinned = entries.remove(index).pinned;
        } else if (entries.size() >= MAX_ENTRIES) {
            int evict = entries.size() - 1;
            while (evict >= 0 && entries.get(evict).pinned) evict--;
            if (evict < 0) return false;
            entries.remove(evict);
        }
        entries.add(0, new Entry(text, pinned));
        return persistOrRestore(before);
    }

    synchronized boolean setPinned(String text, boolean pinned) {
        int index = indexOf(text);
        if (index < 0) return false;
        List<Entry> before = new ArrayList<>(entries);
        entries.set(index, new Entry(text, pinned));
        return persistOrRestore(before);
    }

    synchronized boolean replace(String oldText, String newText) {
        if (!valid(newText)) return false;
        int index = indexOf(oldText);
        if (index < 0) return false;
        int duplicate = indexOf(newText);
        if (duplicate >= 0 && duplicate != index) return false;
        List<Entry> before = new ArrayList<>(entries);
        entries.set(index, new Entry(newText, entries.get(index).pinned));
        return persistOrRestore(before);
    }

    synchronized void togglePin(String text) {
        int index = indexOf(text);
        if (index < 0) return;
        Entry old = entries.get(index);
        setPinned(old.text, !old.pinned);
    }

    synchronized boolean remove(String text) {
        int index = indexOf(text);
        if (index < 0) return false;
        List<Entry> before = new ArrayList<>(entries);
        entries.remove(index);
        return persistOrRestore(before);
    }

    synchronized void clear(boolean includePinned) {
        List<Entry> before = new ArrayList<>(entries);
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (includePinned || !entries.get(i).pinned) entries.remove(i);
        }
        persistOrRestore(before);
    }

    private boolean persistOrRestore(List<Entry> before) {
        if (persist()) return true;
        entries.clear();
        entries.addAll(before);
        return false;
    }

    private boolean persist() {
        if (file == null) return true;
        FileOutputStream out = null;
        try {
            JSONArray saved = new JSONArray();
            for (Entry entry : entries) {
                JSONObject item = new JSONObject();
                item.put("text", entry.text);
                item.put("pinned", entry.pinned);
                saved.put(item);
            }
            out = file.startWrite();
            out.write(saved.toString().getBytes(UTF8));
            file.finishWrite(out);
            return true;
        } catch (Exception ignored) {
            if (out != null) file.failWrite(out);
            return false;
        }
    }
}
