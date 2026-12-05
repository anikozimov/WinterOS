import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Optional release signing. The CI workflow supplies these through environment
// variables when the matching GitHub secrets exist; locally they can be left unset.
val releaseKeystorePath: String? = System.getenv("WINTEROS_KEYSTORE_FILE")
val hasReleaseSigning = releaseKeystorePath != null && File(releaseKeystorePath).exists()

android {
    namespace = "com.winteros"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.winteros"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "1.0.0"
    }

    signingConfigs {
        // Fixed debug key (committed on purpose, it is not a secret): without it every
        // GitHub runner would generate a new random key and Android would refuse to
        // install a new APK over the previous one.
        getByName("debug") {
            storeFile = file("winteros-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = File(releaseKeystorePath!!)
                storePassword = System.getenv("WINTEROS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("WINTEROS_KEY_ALIAS")
                keyPassword = System.getenv("WINTEROS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Lint is not part of producing the APK; never let a warning block a build.
        abortOnError = false
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// The app intentionally has no third-party dependencies: it uses only the Android
// framework, which keeps the APK tiny and the build reproducible.
