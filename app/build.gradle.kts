plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// AI-02 正式服务门禁：独立于 Fake 开关，默认关闭；仅在获得正式联调授权时显式传入
// -PaiProductionEnabled=true 才允许 Release 触发真实 AI 网络/付费操作。
val aiProductionEnabled = (providers.gradleProperty("aiProductionEnabled").orNull ?: "false")
    .equals("true", ignoreCase = true)

android {
    namespace = "com.pockt48.lrc_to_cc_video"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.pockt48.lrc_to_cc_video"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            // 允许与手机上已安装的正式签名包共存，便于真机仪器化测试。
            applicationIdSuffix = ".debug"
            // AI-02：仅 Debug 构建允许使用离线 Fake 分析与模拟上传状态。
            buildConfigField("boolean", "AI_USE_FAKE", "true")
            buildConfigField("boolean", "AI_PRODUCTION_ENABLED", "$aiProductionEnabled")
        }
        release {
            // AI-02：正式构建固定不启用 Fake；真实 AI 网络链路由独立门禁控制，默认关闭。
            buildConfigField("boolean", "AI_USE_FAKE", "false")
            buildConfigField("boolean", "AI_PRODUCTION_ENABLED", "$aiProductionEnabled")
            optimization {
                enable = true
                // 只重打包 androidx。kotlin/kotlinx 曾一并划入重打包范围，导致
                // SequencesKt___SequencesJvmKt 被移到默认包、父类仍留在 kotlin.sequences，
                // release 包启动即 IllegalAccessError（见 08-release-validation.md §5）。
                packageScope = setOf("androidx.**")
            }
            // 生产包只保留手机 ABI。FFmpegKit AAR 内含四种 ABI 共约 61MB 未压缩 .so，
            // 全部打进 APK 会把安装包膨胀一倍以上。x86/x86_64 仅供本地调试包（含模拟器）。
            ndk {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets {
        // 10.5 合成夹具（3.9MB，仓库内 docs 目录已有）直接挂进测试 APK 的资源，
        // 让格式兼容用例自备夹具，不再依赖手动 `adb push files/g104/`。
        getByName("androidTest").assets.srcDir(
            rootProject.layout.projectDirectory.dir("docs/optimization/phase-10.5/fixtures"),
        )
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation("org.json:json:20231013")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    // Phase 9.2: Media3 is the production candidate engine behind ExportEngineKind.
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.media3.common)
    implementation(libs.media3.exoplayer)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // Phase 10.2 生产 remux 引擎：FFmpeg stream copy（TS → MP4，不重编码）。
    // 选型依据见 ADR-0010 与 docs/optimization/phase-10.2/，实测 423s 长回放 1.9s 完成、
    // 输出与桌面 `ffmpeg -c copy` 基线一致；MediaExtractor+MediaMuxer 在同一素材上卡死。
    // 坐标来源：JamaisMagic/ffmpeg-kit-16KB（社区维护 fork，FFmpeg n6.1.4，NDK r27d，
    // LGPL-3.0、min 包、无 GPL 编码器、arm64 .so LOAD 段 16KB 对齐）。
    implementation("io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4")
}
