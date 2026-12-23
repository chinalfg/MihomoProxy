import java.util.Base64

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
        versionCode = 40
        versionName = "0.5.16"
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

// 启动图标以 base64 文本存仓库，配置阶段解码为 PNG（推送通道不支持二进制）
val iconSrc = file("ic_launcher.png.b64")
val iconDst = file("src/main/res/drawable-nodpi/ic_launcher.png")
if (iconSrc.exists()) {
    iconDst.parentFile.mkdirs()
    iconDst.writeBytes(Base64.getDecoder().decode(iconSrc.readText().trim()))
}
