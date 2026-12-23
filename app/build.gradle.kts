import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// 正式 Release 签名只从本机受保护配置读取：仓库根目录未入库的 keystore.properties，
// 或环境变量 MUKE_RELEASE_STORE_FILE / MUKE_RELEASE_STORE_PASSWORD /
// MUKE_RELEASE_KEY_ALIAS / MUKE_RELEASE_KEY_PASSWORD。任一值不得写入仓库或日志。
val releaseKeystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun releaseSigningValue(propertyName: String, envName: String): String? =
    (System.getenv(envName) ?: releaseKeystoreProperties.getProperty(propertyName))
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

val releaseStoreFileValue = releaseSigningValue("storeFile", "MUKE_RELEASE_STORE_FILE")
val releaseStorePassword = releaseSigningValue("storePassword", "MUKE_RELEASE_STORE_PASSWORD")
val releaseKeyAlias = releaseSigningValue("keyAlias", "MUKE_RELEASE_KEY_ALIAS")
val releaseKeyPassword = releaseSigningValue("keyPassword", "MUKE_RELEASE_KEY_PASSWORD")
val releaseSigningValues = listOf(
    releaseStoreFileValue,
    releaseStorePassword,
    releaseKeyAlias,
    releaseKeyPassword,
)
val releaseSigningConfigured = releaseSigningValues.all { it != null }
if (releaseSigningValues.any { it != null } && !releaseSigningConfigured) {
    error(
        "正式 Release 签名配置不完整：请同时提供 storeFile/storePassword/keyAlias/keyPassword " +
            "（keystore.properties 或 MUKE_RELEASE_* 环境变量），不得只配置其中一部分。",
    )
}
val releaseStoreFile: File? = releaseStoreFileValue?.let { path ->
    val candidate = File(path)
    if (candidate.isAbsolute) candidate else rootProject.file(path)
}
if (releaseSigningConfigured && releaseStoreFile?.isFile != true) {
    error("正式 Release keystore 文件不存在或不可读：${releaseStoreFile?.path ?: "(empty)"}")
}

// 正式发布打包门禁：请求正式 Release 打包任务但缺少完整签名资料时，在配置阶段明确失败。
// 仅拦截正式打包；Debug / aiInt / testReleaseUnitTest / lintRelease 不依赖正式签名。
val releasePackagingTaskNames = setOf(
    "assembleRelease",
    "bundleRelease",
    "packageRelease",
    "packageReleaseBundle",
    "signReleaseBundle",
    "installRelease",
    "build",
)
val requestedReleasePackaging = gradle.startParameter.taskNames.any { requested ->
    requested.substringAfterLast(':') in releasePackagingTaskNames
}
if (requestedReleasePackaging && !releaseSigningConfigured) {
    throw GradleException(
        "正式 Release 签名资料缺失，已阻止打包：请提供未入库的 keystore.properties" +
            "（参考 keystore.properties.example）或完整设置 MUKE_RELEASE_STORE_FILE / " +
            "MUKE_RELEASE_STORE_PASSWORD / MUKE_RELEASE_KEY_ALIAS / MUKE_RELEASE_KEY_PASSWORD " +
            "环境变量。签名资料不得提交到仓库或在日志中打印。",
    )
}

// 版本号支持构建参数覆盖（正式发布流水线传入），默认保持当前发布身份不变。
// 不修改既有 applicationId 与历史版本；versionCode 必须为正整数，单调递增由发布流程保证。
val appVersionCode = providers.gradleProperty("mukeVersionCode").orNull?.let { raw ->
    raw.trim().toIntOrNull()?.takeIf { it > 0 }
        ?: throw GradleException("mukeVersionCode 必须为正整数：$raw")
} ?: 1
val appVersionName = providers.gradleProperty("mukeVersionName").orNull?.let { raw ->
    raw.trim().takeIf { it.matches(Regex("[0-9]+(\\.[0-9]+){1,3}([-+][A-Za-z0-9.-]+)?")) }
        ?: throw GradleException("mukeVersionName 格式无效（示例 1.0 或 1.2.0-rc1）：$raw")
} ?: "1.0"

// AI-02 正式服务门禁：独立于 Fake 开关，默认关闭；仅在获得正式联调授权时显式传入
// -PaiProductionEnabled=true 才允许 Release 触发真实 AI 网络/付费操作。
val aiProductionEnabled = (providers.gradleProperty("aiProductionEnabled").orNull ?: "false")
    .equals("true", ignoreCase = true)
// Debug 包默认直连生产服务（关闭 Fake）；需要离线样例数据时可显式传入 -PaiDebugProduction=false。
val aiDebugProductionEnabled = (providers.gradleProperty("aiDebugProduction").orNull ?: "true")
    .equals("true", ignoreCase = true)

// AI-INT 内部联调构建（aiInt）：独立 applicationId，Fake 关闭，真实服务门禁默认关闭。
// 仅当显式传入 -PaiIntProductionEnabled=true 且 -PaiIntServerHost=<测试服务主机名> 时才放行真实网络调用，
// 且只允许访问该主机。普通 Debug / Release 不受这两个属性影响。
val aiIntServerHost = (providers.gradleProperty("aiIntServerHost").orNull ?: "").trim()
require(aiIntServerHost.matches(Regex("[A-Za-z0-9.-]*"))) { "aiIntServerHost 只能是主机名" }
val aiIntProductionEnabled = (providers.gradleProperty("aiIntProductionEnabled").orNull ?: "false")
    .equals("true", ignoreCase = true) && aiIntServerHost.isNotEmpty()
android {
    namespace = "com.pockt48.lrc_to_cc_video"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.pockt48.lrc_to_cc_video"
        minSdk = 28
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // vivo/iQOO 会拦截后台启动 Activity，导致 Compose 仪器化测试卡在 Activity 启动阶段；
        // 通过 RunListener 在测试开始前以 shell 身份建立应用任务栈（非 vivo 设备自动跳过）。
        testInstrumentationRunnerArguments["listener"] =
            "com.pockt48.lrc_to_cc_video.testing.VivoForegroundBootstrapListener"
        // 非空时真实 AI 网络调用仅允许访问该主机；仅 aiInt 构建会设置。
        buildConfigField("String", "AI_ALLOWED_HOST", "\"\"")
    }

    signingConfigs {
        if (releaseSigningConfigured) {
            create("release") {
                storeFile = requireNotNull(releaseStoreFile)
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        debug {
            // 允许与手机上已安装的正式签名包共存，便于真机仪器化测试。
            applicationIdSuffix = ".debug"
            // AI-02：Debug 默认关闭 Fake 并开启生产门禁，直接连接生产服务；
            // 显式传入 -PaiDebugProduction=false 时回退离线 Fake，便于无网络调试。
            buildConfigField("boolean", "AI_USE_FAKE", "${!aiDebugProductionEnabled}")
            buildConfigField("boolean", "AI_PRODUCTION_ENABLED", "$aiDebugProductionEnabled")
        }
        release {
            if (releaseSigningConfigured) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        // AI-INT 内部联调构建：与 Debug、Release 隔离安装（.aiint）。禁止 Fake；默认不放行真实服务。
        create("aiInt") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".aiint"
            versionNameSuffix = "-aiint"
            buildConfigField("boolean", "AI_USE_FAKE", "false")
            buildConfigField("boolean", "AI_PRODUCTION_ENABLED", "$aiIntProductionEnabled")
            buildConfigField("String", "AI_ALLOWED_HOST", "\"$aiIntServerHost\"")
        }
    }
    testOptions {
        // JVM 测试中 android.util.Log 返回默认值，便于覆盖带日志的失败分支。
        unitTests.isReturnDefaultValues = true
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

// vivo/iQOO 测试机：connectedDebugAndroidTest 期间后台自动点击安装确认页，
// 避免 UTP 重装 APK 时被「安全守护」拦截页阻塞；非 vivo 设备脚本直接退出。
val vivoInstallWatchScript = rootProject.file("tools/vivo-install-automation.sh").absolutePath
val vivoInstallWatchStopFile = layout.buildDirectory.file("tmp/vivo-install-watch.stop").get().asFile.absolutePath
val vivoInstallWatchLogFile = layout.buildDirectory.file("tmp/vivo-install-watch.log").get().asFile.absolutePath

val startVivoInstallWatch = tasks.register<Exec>("startVivoInstallWatch") {
    val script = vivoInstallWatchScript
    val stop = vivoInstallWatchStopFile
    val log = vivoInstallWatchLogFile
    val dir = File(stop).parentFile?.absolutePath.orEmpty()
    commandLine(
        "bash", "-c",
        "mkdir -p \"$dir\"; : > \"$log\"; rm -f \"$stop\"; " +
            "nohup bash \"$script\" watch --stop-file \"$stop\" >> \"$log\" 2>&1 < /dev/null &",
    )
    outputs.upToDateWhen { false }
}

val stopVivoInstallWatch = tasks.register<Exec>("stopVivoInstallWatch") {
    val stop = vivoInstallWatchStopFile
    val dir = File(stop).parentFile?.absolutePath.orEmpty()
    commandLine("bash", "-c", "mkdir -p \"$dir\" && : > \"$stop\"")
    outputs.upToDateWhen { false }
}

tasks.matching { it.name == "connectedDebugAndroidTest" }.configureEach {
    dependsOn(startVivoInstallWatch)
    finalizedBy(stopVivoInstallWatch)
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
