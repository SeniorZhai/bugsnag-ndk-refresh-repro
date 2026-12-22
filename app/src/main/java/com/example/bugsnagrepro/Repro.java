package com.example.bugsnagrepro;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import com.bugsnag.android.Bugsnag;
import com.bugsnag.android.Configuration;
import com.bugsnag.android.Delivery;
import com.bugsnag.android.DeliveryParams;
import com.bugsnag.android.DeliveryStatus;
import com.bugsnag.android.EventPayload;
import com.bugsnag.android.Session;
import com.bugsnag.android.ndk.BugsnagNDK;

/**
 * Modes:
 * launch  - only start Bugsnag and wait for the launch period to end
 * refresh - call refreshSymbolTable() in a loop
 * churn   - refresh while other threads create and remove memory mappings
 * control - same churn, without any refresh
 * nullref - make the first /proc/self/maps parse fail (see FirstParseFailure), then simply wait for the launch period to end
 * probe   - deliberately raise SIGSEGV while the main thread is inside refreshSymbolTable(), to see how BugSnag reports a crash there
 */
final class Repro {
    static final String TAG = "BugsnagRepro";

    static void start(Context context, Intent intent, Runnable done) {
        String mode = intent.getStringExtra("mode") == null ? "launch" : intent.getStringExtra("mode");
        long launchMs = intent.getIntExtra("launchMs", 5000);
        long seconds = intent.getIntExtra("seconds", 8);

        Configuration config = new Configuration("00000000000000000000000000000000");
        config.getEnabledErrorTypes().setNdkCrashes(true);
        config.setLaunchDurationMillis(launchMs);
        config.setAutoTrackSessions(false);
        config.setDelivery(new Delivery() { // never send anything
            @Override
            public DeliveryStatus deliver(EventPayload payload, DeliveryParams params) {
                if (payload.getEvent() != null) {
                    payload.getEvent().getErrors().forEach(error -> {
                        Log.i(TAG, "REPORT " + error.getErrorClass() + ": " + error.getErrorMessage());
                        error.getStacktrace().stream().limit(12).forEach(frame ->
                                Log.i(TAG, "REPORT   " + frame.getMethod() + " (" + frame.getFile() + ")"));
                    });
                }
                return DeliveryStatus.DELIVERED;
            }

            @Override
            public DeliveryStatus deliver(Session payload, DeliveryParams params) {
                return DeliveryStatus.DELIVERED;
            }
        });
        if (mode.equals("nullref")) FirstParseFailure.arm(context);
        Bugsnag.start(context.getApplicationContext(), config);
        if (mode.equals("nullref")) FirstParseFailure.release();
        Log.i(TAG, "START mode=" + mode + " launchMs=" + launchMs + " seconds=" + seconds);

        if (mode.equals("probe")) probe();

        long end = SystemClock.elapsedRealtime() + seconds * 1000;
        if (mode.equals("churn") || mode.equals("control")) {
            for (int i = 0; i < 4; i++) new Thread(() -> churn(end), "churn-" + i).start();
        }
        new Thread(() -> {
            long count = 0;
            while (SystemClock.elapsedRealtime() < end) {
                if (mode.equals("refresh") || mode.equals("churn")) {
                    BugsnagNDK.refreshSymbolTable();
                    if (++count % 500 == 0) Log.i(TAG, "PROGRESS refreshes=" + count);
                } else {
                    SystemClock.sleep(50);
                }
            }
            Log.i(TAG, "DONE mode=" + mode + " refreshes=" + count);
            done.run();
        }, "repro").start();
    }

    private static void probe() {
        new Thread(() -> {
            SystemClock.sleep(1500);
            try {
                Os.kill(Os.getpid(), OsConstants.SIGSEGV);
            } catch (Exception e) {
                Log.e(TAG, "probe failed", e);
            }
        }, "probe").start();
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            long stop = SystemClock.elapsedRealtime() + 4000;
            while (SystemClock.elapsedRealtime() < stop) BugsnagNDK.refreshSymbolTable();
        });
    }

    private static void churn(long end) {
        long page = Os.sysconf(OsConstants._SC_PAGESIZE);
        try {
            while (SystemClock.elapsedRealtime() < end) {
                long[] maps = new long[64];
                for (int i = 0; i < maps.length; i++) {
                    // Alternate protections so neighbouring mappings are not merged.
                    int prot = i % 2 == 0 ? OsConstants.PROT_READ : OsConstants.PROT_READ | OsConstants.PROT_WRITE;
                    maps[i] = Os.mmap(0, page, prot, OsConstants.MAP_PRIVATE | OsConstants.MAP_ANONYMOUS, new java.io.FileDescriptor(), 0);
                }
                Thread thread = new Thread(() -> { });
                thread.start();
                thread.join();
                for (long map : maps) Os.munmap(map, page);
            }
        } catch (Exception e) {
            Log.e(TAG, "churn failed", e);
        }
    }
}
