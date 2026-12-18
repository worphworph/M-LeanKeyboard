package com.liskovsoft.leankeyboard.ime;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
/** Restart the already paired, enabled default IME clipboard lane after boot. */
public final class ClipboardRelayBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) ||
                Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            ClipboardRelayService.ensureStarted(context, false);
        }
    }
}
