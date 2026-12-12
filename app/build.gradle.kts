plugins {
    id("com.android.application")
}

android {
    namespace = "com.finrw.musicisme"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.finrw.musicisme"
        minSdk = 24
        targetSdk = 34
        versionCode = 2
        versionName = "0.2"
    }

    // Kunci tanda tangan tetap, supaya APK versi baru bisa menimpa versi lama
    signingConfigs {
        create("stable") {
            storeFile = file("../keystore/musicisme.jks")
            storePassword = "musicisme"
            keyAlias = "musicisme"
            keyPassword = "musicisme"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("stable")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
