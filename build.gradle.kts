// Top-level build file where you can add configuration options common to all sub-projects/modules.

// AGP 9 内置 Kotlin 默认绑定 KGP 2.2.10（metadata 2.2.0）。这里按 AGP 官方说明显式引入
// 更高版本的 KGP，使内置 Kotlin 编译、Compose 编译器插件与 KSP 统一到 Kotlin 2.3.20，
// 从而消除 kotlin.Pair 等标准库类的 INCOMPATIBLE_CLASS 报错。
// 版本需与 gradle/libs.versions.toml 中的 `kotlin` 保持一致。
buildscript {
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.20")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}
