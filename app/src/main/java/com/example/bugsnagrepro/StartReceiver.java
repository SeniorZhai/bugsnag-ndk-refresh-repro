package com.example.bugsnagrepro;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts the process without any UI. */
public class StartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        PendingResult result = goAsync();
        Repro.start(context, intent, result::finish);
    }
}
