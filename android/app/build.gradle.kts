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
        versionCode = 17
        versionName = "0.4.3"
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

    sourceSets {
        getByName("main") {
            res.srcDir(layout.buildDirectory.dir("generated/launcherIcon/res"))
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

// 启动图标以 base64 文本存仓库，构建前解码为 PNG（推送通道不支持二进制）
val decodeLauncherIcon = tasks.register("decodeLauncherIcon") {
    val src = file("ic_launcher.png.b64")
    val dst = layout.buildDirectory.file("generated/launcherIcon/res/drawable-nodpi/ic_launcher.png").get().asFile
    inputs.file(src)
    outputs.file(dst)
    doLast {
        dst.parentFile.mkdirs()
        dst.writeBytes(java.util.Base64.getDecoder().decode(src.readText().trim()))
    }
}
tasks.named("preBuild") { dependsOn(decodeLauncherIcon) }
tasks.matching { it.name.contains("Resources") && (it.name.startsWith("merge") || it.name.startsWith("process")) }
    .configureEach { dependsOn(decodeLauncherIcon) }
