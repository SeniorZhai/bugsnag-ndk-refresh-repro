# bugsnag-android: null pointer crash in `bsg_unwinder_refresh()`

If the first read of `/proc/self/maps` fails while the NDK plugin is being installed, the app crashes with a
SIGSEGV on the `Bugsnag Default` thread when the launch period ends (5 seconds after start by default).

## Cause

In [`stack_unwinder.cpp`](https://github.com/bugsnag/bugsnag-android/blob/v6.29.0/bugsnag-plugin-android-ndk/src/main/jni/utils/stack_unwinder.cpp):

1. `bsg_unwinder_init()` only sets `crash_time_unwinder` if `crash_time_maps->Parse()` succeeds. Otherwise it stays null.
2. When the launch period ends, `NativeBridge` runs `refreshSymbolTable()` on the background executor.
3. `bsg_unwinder_refresh()` parses the maps again. If that succeeds, it runs `delete old_unwinder->GetMaps()` without
   checking `old_unwinder` for null.

## Run

Needs a connected device (only tested on arm64), and `sdk.dir` in `local.properties` or `ANDROID_HOME`.

```
./gradlew :app:assembleRelease                              # BugSnag 6.29.0
./gradlew :app:assembleRelease -PbugsnagVersion=6.28.1      # another version
adb install -r app/build/outputs/apk/release/app-release.apk

./run.sh nullref 5 9 5000 ui    # default launch period: crashes
./run.sh nullref 5 9 0 ui       # launchDurationMillis = 0: no refresh, no crash
```

Set `SERIAL=<device>` if more than one device is connected. Logs are written to `results/`.
The app uses a dummy API key and a no-op `Delivery`, so nothing is sent to BugSnag.

## Results

Huawei TAS-AL00, Android 12, arm64:

| BugSnag | `launchDurationMillis` | Starts | Crashes |
|---|---|---|---|
| 6.29.0 | 5000 | 5 | 5 |
| 6.28.1 | 5000 | 5 | 5 |
| 6.29.0 | 0 | 5 | 0 |
| 6.28.1 | 0 | 5 | 0 |

```
signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x10
Cause: null pointer dereference
name: Bugsnag Default
  #00 libbugsnag-ndk.so
  #01 libart.so (art_quick_generic_jni_trampoline)
  #02 libart.so (nterp_helper)
  #03 base.vdex
  #04 boot.oat (java.util.concurrent.Executors$RunnableAdapter.call)
  #05 boot.oat (java.util.concurrent.FutureTask.run)
```

## How the first failure is forced

`FirstParseFailure` uses up all file descriptors just before the native `install()`, so `/proc/self/maps` cannot be
opened, and releases them once `Bugsnag.start()` returns. Everything after that is the SDK's normal behaviour.

This is a deliberate fault injection. It shows that the null dereference is reachable, not why the first parse would
fail on a real device.

The ANR module is excluded because its Looper thread aborts while no descriptor is free. Excluding it also drops the
consumer R8 rule for `com.bugsnag.android.ErrorType`, which the NDK library looks up by name, so the rule is repeated in
`app/proguard-rules.pro`.

## Other modes

`launch`, `refresh`, `churn`, `control` and `probe` are described in `Repro.java`. Without the forced failure, repeated
refreshes and cold starts did not crash.
