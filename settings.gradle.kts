pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "gamma-program"
include(":core")
// The Android app needs the Android SDK. Skip it with -PcoreOnly to build/test the pure-Kotlin core alone.
if (!providers.gradleProperty("coreOnly").isPresent) include(":app")
