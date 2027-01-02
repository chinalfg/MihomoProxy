import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mihomobox.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mihomobox.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 79
        versionName = "0.5.34"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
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
            // R8 删死代码+混淆+资源收缩，APK 瘦身；JNI/gomobile/JS 桥保留规则见 proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
    // Compose BOM 2026.06.01（ui 1.11.4，与 compileSdk 36 兼容；1.12 起要求 compileSdk 37）
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // 策略组 icon 链接常见 SVG，BitmapFactory 解不了，用 AndroidSVG 渲染
    implementation("com.caverock:androidsvg-aar:1.4")
}

// 启动图标以 base64 文本存仓库，配置阶段解码为 PNG（推送通道不支持二进制）
val iconSrc = file("ic_launcher.png.b64")
val iconDst = file("src/main/res/drawable-nodpi/ic_launcher.png")
if (iconSrc.exists()) {
    iconDst.parentFile.mkdirs()
    iconDst.writeBytes(Base64.getDecoder().decode(iconSrc.readText().trim()))
}
