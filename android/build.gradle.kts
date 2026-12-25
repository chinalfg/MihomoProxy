plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 内置 Kotlin，不再单独 apply org.jetbrains.kotlin.android；
    // Compose 编译器插件仍需单独声明，版本即 Kotlin 版本。
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
