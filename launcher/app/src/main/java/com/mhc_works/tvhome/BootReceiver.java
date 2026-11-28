package com.mhc_works.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After an app update, puts this launcher back among the Home candidates if the crash guard took it out. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) CrashGuard.restoreHome(context);
    }
}
