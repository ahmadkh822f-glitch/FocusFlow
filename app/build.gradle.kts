plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.focusflow.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.focusflow.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        // Release signing is opt-in: provide keystore/focusflow-release.jks (see keystore/README.txt)
        // or set FOCUSFLOW_KEYSTORE_PATH / FOCUSFLOW_KEYSTORE_PASSWORD / FOCUSFLOW_KEY_ALIAS / FOCUSFLOW_KEY_PASSWORD.
        val keystorePath = System.getenv("FOCUSFLOW_KEYSTORE_PATH") ?: "keystore/focusflow-release.jks"
        val keystoreFile = rootProject.file(keystorePath)
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = keystoreFile
                storePassword = System.getenv("FOCUSFLOW_KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("FOCUSFLOW_KEY_ALIAS") ?: "focusflow"
                keyPassword = System.getenv("FOCUSFLOW_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Falls back to the debug signing key when no release keystore is present,
            // so the release APK is always installable.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        buildConfig = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
}
