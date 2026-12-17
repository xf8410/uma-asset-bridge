plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "cn.uma.bridge"
    compileSdk = 34

    defaultConfig {
        applicationId = "cn.uma.bridge"
        minSdk = 24
        targetSdk = 34
        versionCode = 26
        versionName = "0.25.1"
    }

    signingConfigs {
        create("fixed") {
            storeFile = rootProject.file("keystore/uma.jks")
            storePassword = "umabridge2026"
            keyAlias = "uma"
            keyPassword = "umabridge2026"
        }
    }
    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixed")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}
