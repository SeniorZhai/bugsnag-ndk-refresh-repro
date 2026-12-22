package com.example.bugsnagrepro;

import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Process;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;

import java.io.File;
import java.io.FileDescriptor;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * Makes the /proc/self/maps read in bsg_unwinder_init() fail by using up all file descriptors.
 *
 * The SDK creates the bugsnag/native directory right before its native install(), after the library has
 * loaded. All but a few descriptors are taken in advance, and the rest as soon as that directory appears.
 */
final class FirstParseFailure {
    private static final int SPARE = 24;
    private static final List<FileDescriptor> HELD = new ArrayList<>();
    private static volatile boolean stop;
    private static Thread watcher;

    static void arm(Context context) {
        File dir = new File(context.getCacheDir(), "bugsnag/native");
        File[] files = dir.listFiles();
        if (files != null) for (File file : files) file.delete();
        dir.delete();
        if (dir.exists()) throw new IllegalStateException("could not remove " + dir);

        // Start the framework's ConnectivityThread now; its Looper aborts when no descriptor is free.
        context.getSystemService(ConnectivityManager.class)
                .registerDefaultNetworkCallback(new ConnectivityManager.NetworkCallback());
        SystemClock.sleep(300);

        takeAll();
        for (int i = 0; i < SPARE; i++) close(HELD.remove(HELD.size() - 1));

        CountDownLatch ready = new CountDownLatch(1);
        watcher = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
            ready.countDown();
            while (!stop) {
                if (dir.exists()) {
                    // Keep taking descriptors that other threads give back until install() is over.
                    while (!stop) takeAll();
                }
            }
        }, "fd-watcher");
        watcher.start();
        try {
            ready.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    static void release() {
        stop = true;
        try {
            watcher.join();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        int count = HELD.size();
        for (FileDescriptor fd : HELD) close(fd);
        HELD.clear();
        Log.i(Repro.TAG, "RELEASED " + count + " descriptors");
    }

    private static void takeAll() {
        try {
            while (true) HELD.add(Os.open("/dev/null", OsConstants.O_RDONLY, 0));
        } catch (ErrnoException ignored) {
            // EMFILE
        }
    }

    private static void close(FileDescriptor fd) {
        try {
            Os.close(fd);
        } catch (ErrnoException ignored) {
        }
    }
}
