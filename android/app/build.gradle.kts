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
        versionCode = 79
        versionName = "0.5.33"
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
            // 同时启用 v1/v2/v3，兼容荣耀等机型的安装校验与第三方 APK 检测工具
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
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
