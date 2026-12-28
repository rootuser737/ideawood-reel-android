plugins {
    id("com.android.application")
}

android {
    namespace = "com.ideawood.reel"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ideawood.reel"
        minSdk = 29
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Same signing key on every build, so each APK installs as an update over the last.
    val ks = System.getenv("REEL_KEYSTORE_PATH")
    signingConfigs {
        if (ks != null && file(ks).exists()) {
            create("reel") {
                storeFile = file(ks)
                storePassword = System.getenv("REEL_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("REEL_KEY_ALIAS")
                keyPassword = System.getenv("REEL_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfigs.findByName("reel")?.let { signingConfig = it }
        }
    }
    // FFmpeg ships as libffmpeg.so and is run as a program, so it must be unpacked on install.
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}
