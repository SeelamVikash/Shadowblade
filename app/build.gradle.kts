plugins {
    id("com.android.application")
}

android {
    namespace = "com.shadowblade.stealth"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.shadowblade.stealth"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    androidResources {
        noCompress += "json"
    }
}

dependencies {
    // Zero external runtime dependencies: pure Android SDK + Kotlin stdlib
    // Keeps APK tiny (~5 MB), cold start < 1s, and fully offline-buildable.
}
