plugins {
    id("com.android.application")
}

android {
    namespace = "com.mihomobox.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mihomobox.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 11
        versionName = "0.2.9"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    signingConfigs {
        create("release") {
            storeFile = file("../keystore/mihomobox.jks")
            storePassword = "mihomobox"
            keyAlias = "mihomobox"
            keyPassword = "mihomobox"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

dependencies {
    implementation(files("libs/mobilebox.aar"))
}
