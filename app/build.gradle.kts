plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.rotation.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rotation.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.2"
    }

    signingConfigs {
        // A fixed key kept in the repo, so every new build installs over the last one.
        create("rotation") {
            storeFile = file("rotation.keystore")
            storePassword = "rotation-app"
            keyAlias = "rotation"
            keyPassword = "rotation-app"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("rotation")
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
