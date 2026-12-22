plugins { id("com.android.application") }

val bugsnagVersion = providers.gradleProperty("bugsnagVersion").getOrElse("6.29.0")

android {
    namespace = "com.example.bugsnagrepro"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.example.bugsnagrepro"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = bugsnagVersion
    }
    packaging { jniLibs { useLegacyPackaging = true } }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    implementation("com.bugsnag:bugsnag-android:$bugsnagVersion") {
        // The ANR plugin starts a Looper thread, which aborts while the nullref mode holds every descriptor.
        exclude(module = "bugsnag-plugin-android-anr")
    }
}
