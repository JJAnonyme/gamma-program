plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    id("app.cash.paparazzi") version "1.3.5"
}

android {
    namespace = "trainer.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "trainer.app"
        minSdk = 29
        targetSdk = 35
        // CI sets GITHUB_RUN_NUMBER, so every build on GitHub is numbered higher than the last;
        // the in-app updater compares these numbers.
        val run = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
        versionCode = if (run != null) 1000 + run else 6
        versionName = if (run != null) "1.$run" else "0.6-local"
    }

    // Release key: app/signing.p12.enc is the key, encrypted; CI decrypts it to signing.p12 with the
    // SIGNING_PASSWORD secret (see .github/workflows). Without both, release builds use the debug key
    // (fine for local checks; such builds can't update an installed copy).
    val releasePassword = System.getenv("SIGNING_PASSWORD")
    val releaseKey = file("signing.p12")
    signingConfigs {
        if (releasePassword != null && releaseKey.exists()) create("release") {
            storeFile = releaseKey
            storeType = "PKCS12"
            storePassword = releasePassword
            keyAlias = "gamma"
            keyPassword = releasePassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Sign in with Google (authorization for the drive.file scope).
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    testImplementation("junit:junit:4.13.2")
}
