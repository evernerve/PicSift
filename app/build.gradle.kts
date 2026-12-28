plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.evernerve.picsift"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.evernerve.picsift"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 5
        versionName = "2.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            // A committed debug keystore, not the auto-generated one.
            //
            // Every CI runner starts clean, so AGP generates a *fresh* debug key on each build.
            // Consecutive CI builds therefore have different signatures, and installing one over
            // the last fails with INSTALL_FAILED_UPDATE_INCOMPATIBLE. The only way through is to
            // uninstall first, which wipes app data -- meaning every single update would silently
            // destroy the decision ledger and all sweep progress.
            //
            // Committing this is safe and standard: it carries the same publicly known credentials
            // as Android's own default debug keystore. It signs nothing that anyone trusts, and it
            // must never be used for a release build.
            storeFile = rootProject.file("keystore/picsift-debug.jks")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }

        // Release signing is configured only when the key is actually present, which on CI means
        // when the secrets are set. Declaring it unconditionally would break every local or forked
        // build with "keystore not found" -- and a fork must stay buildable without your private key.
        val releaseStore = rootProject.file("release-secrets/picsift-release.jks")
        if (releaseStore.exists()) {
            create("release") {
                storeFile = releaseStore
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS") ?: "picsift"
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // R8 shrinks and obfuscates. Kept on because the release APK is what people download,
            // and an unshrunk Compose app is meaningfully larger for no benefit.
            // The picture models need native code. Phones are ARM; the emulator that records the
            // demo is not, and asks for its own with -Pemulator.
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
                if (project.hasProperty("emulator")) abiFilters += "x86_64"
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Falls back to unsigned when the key is absent, so `assembleRelease` still succeeds in
            // a fork or a clean clone. CI signs it because the workflow writes the key first.
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

// Top-level, not nested inside android {}. The nested form appears in the wild but resolves
// against a different extension and is a needless gamble when CI is the only compiler.
kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.coil.compose)
    implementation(libs.coil.video)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)

    implementation(libs.androidx.work.runtime)

    implementation(libs.litert)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
