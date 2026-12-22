# Excluding the ANR module also drops its consumer rule for ErrorType, which the NDK library looks up by name.
-keep class com.bugsnag.android.ErrorType { *; }
