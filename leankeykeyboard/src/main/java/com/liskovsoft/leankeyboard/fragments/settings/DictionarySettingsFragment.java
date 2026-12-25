package com.liskovsoft.leankeyboard.fragments.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.leanback.widget.GuidanceStylist.Guidance;
import com.liskovsoft.leankeykeyboard.R;
import com.liskovsoft.leankeyboard.backup.DictionaryBackupActivity;
import com.liskovsoft.leankeyboard.ime.LocalWordStore;
import com.liskovsoft.leankeyboard.utils.LeanKeyPreferences;

/** All learned-dictionary settings in one native Guided Step menu. */
public class DictionarySettingsFragment extends BaseSettingsFragment {
    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
        LeanKeyPreferences prefs = LeanKeyPreferences.instance(context);
        addCheckedAction(R.string.local_learning_title, R.string.local_learning_desc,
                prefs::getLocalLearningEnabled, prefs::setLocalLearningEnabled);
        addNextAction(R.string.dictionary_entries_title,
                () -> startActivity(new Intent(context, DictionaryEntriesActivity.class)));
        addNextAction(R.string.local_learning_clear, () -> new AlertDialog.Builder(context)
                .setTitle(R.string.local_learning_clear)
                .setMessage(R.string.dictionary_clear_backup_warning)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    if (!LocalWordStore.get(context).clear())
                        android.widget.Toast.makeText(context, R.string.dictionary_entries_changed, android.widget.Toast.LENGTH_SHORT).show();
                }).show());
        addNextAction(R.string.dictionary_settings_backup,
                () -> startActivity(new Intent(context, DictionaryBackupActivity.class)));
    }

    @NonNull
    @Override
    public Guidance onCreateGuidance(Bundle savedInstanceState) {
        Drawable icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_launcher);
        return new Guidance(getString(R.string.dictionary_settings_title),
                getString(R.string.dictionary_settings_desc), "", icon);
    }
}
