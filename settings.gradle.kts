pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
    plugins { id("com.android.application") version "9.5.3" }
}
dependencyResolutionManagement { repositories { google(); mavenCentral() } }
rootProject.name = "bugsnag-ndk-refresh-repro"
include(":app")
