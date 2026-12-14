import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Every GitHub Actions run gets a higher versionCode, so each new APK installs as an update.
val ciBuildNumber: Int = providers.environmentVariable("GITHUB_RUN_NUMBER")
    .map { it.toInt() }
    .getOrElse(1)

// Release signing comes from environment variables (GitHub Actions secrets in CI, your shell
// locally). Without them, debug builds use the standard debug key and release builds are unsigned.
fun nonBlankEnv(name: String) = providers.environmentVariable(name).filter { it.isNotBlank() }

val releaseKeystorePath = nonBlankEnv("ANDROID_KEYSTORE_PATH")
val releaseKeystorePassword = nonBlankEnv("ANDROID_KEYSTORE_PASSWORD")
val releaseKeyAlias = nonBlankEnv("ANDROID_KEY_ALIAS")
val releaseKeyPassword = nonBlankEnv("ANDROID_KEY_PASSWORD").orElse(releaseKeystorePassword)
val hasReleaseKey = releaseKeystorePath.isPresent &&
    releaseKeystorePassword.isPresent &&
    releaseKeyAlias.isPresent

android {
    namespace = "io.github.cng605568art.browser"
    // GeckoView 162 and Compose 1.13 are built against the Android 17 QPR2 SDK (API 37.2).
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.cng605568art.browser"
        // GeckoView 145+ requires Android 8.0.
        minSdk = 26
        // 36, not 37: apps targeting Android 17 lose local-network access (router pages,
        // NAS dashboards, localhost dev servers) until the user grants a runtime permission.
        targetSdk = 36
        versionCode = ciBuildNumber
        versionName = "1.0.0"

        buildConfigField("String", "GECKOVIEW_VERSION", "\"${libs.versions.geckoview.get()}\"")
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(releaseKeystorePath.get())
                storePassword = releaseKeystorePassword.get()
                keyAlias = releaseKeyAlias.get()
                keyPassword = releaseKeyPassword.get()
            }
        }
    }

    buildTypes {
        debug {
            // With a release key present, debug APKs share its signature so they update in place.
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseKey) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // aapt skips asset folders whose names start with "_" by default. uBlock Origin keeps its
        // translations in _locales/, and Gecko refuses to load an extension whose default_locale
        // folder is missing, so only version-control and OS junk files are skipped here.
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~"
    }

    splits {
        abi {
            // One APK per CPU type instead of a single APK carrying three copies of Gecko.
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    packaging {
        jniLibs {
            // Compressed native libraries keep the Gecko APK download roughly half the size.
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

val bundledUblockManifest: File =
    layout.projectDirectory.file("src/main/assets/extensions/ublock_origin/manifest.json").asFile

val verifyBundledExtensions = tasks.register("verifyBundledExtensions") {
    group = "verification"
    description = "Stops the build when the bundled uBlock Origin files are missing."
    val manifest = bundledUblockManifest
    doLast {
        if (!manifest.isFile) {
            throw GradleException(
                "uBlock Origin is not bundled: ${manifest.path} does not exist. " +
                    "GitHub Actions downloads it automatically; for a local build, follow " +
                    "\"Build locally\" in README.md to unpack the official .xpi into that folder.",
            )
        }
    }
}

tasks.named("preBuild") {
    dependsOn(verifyBundledExtensions)
}

dependencies {
    implementation(libs.geckoview)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.windowsizeclass)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
}
