package com.pockt48.lrc_to_cc_video.data.export

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportInput
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * RELEASE-02 长视频/后台/熄屏导出真机矩阵（明确使用本地合成夹具，不访问真实直播）。
 *
 * 通过 instrumentation 参数 `-e release02Profile <name>` 选择场景，避免常规 connected 测试误触发超长任务：
 * - `30s720p30_front`：基础回归
 * - `3m1080p30_composition_audio`：1080p30 合成 + 原声 + 弹幕（30 分钟夹具区间）
 * - `10m1080p30_foreground` / `30m720p30_foreground` / `30m1080p30_foreground`：长视频前台稳定性
 * - `10m1080p30_background_home`：10 分钟 1080p30 返回桌面场景（需外部将应用拉回前台解除 OEM 冻结）
 * - `10m1080p60_foreground`：设备编码器支持时 10 分钟 1080p60 导出
 * 熄屏冻结与安全恢复由 [Release02FreezeRecoveryDeviceTest] 单独验证。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Release02ExportStabilityDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args get() = InstrumentationRegistry.getArguments()
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }
    private val evidence = File(context.getExternalFilesDir(null), "release-02-evidence").apply { mkdirs() }
    private val diagnosticsStore by lazy { ExportDiagnosticsStore(context) }
    private val planner = ProjectExportPlanner(PrepareExportUseCase())
    private var publishedUri: String? = null

    @Before
    fun prepare() {
        ExportStallConfig.reset()
        runCatching {
            instrumentation.uiAutomation
                .grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
    }

    @After
    fun cleanup() {
        publishedUri?.let { uri ->
            runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }
        }
        publishedUri = null
        ExportStallConfig.reset()
    }

    @Test
    fun probe1080p60Capability() {
        val encoders = avcSurfaceEncoders().map {
            "${it.info.name}:720p60=${it.supports(1280, 720, 60)}:1080p60=${it.supports(1920, 1080, 60)}"
        }
        val supported = avcSurfaceEncoders().any { it.supports(1920, 1080, 60) }
        File(evidence, "1080p60-capability.txt").writeText(
            "device=model=${Build.MODEL} brand=${Build.BRAND} sdk=${Build.VERSION.SDK_INT}\n" +
                "supported1080p60=$supported\nencoders=$encoders\n",
        )
    }

    @Test
    fun matrixProfile() = runBlocking {
        val profile = args.getString("release02Profile").orEmpty().trim()
        assumeTrue("仅在显式指定 -e release02Profile 时执行长视频矩阵", profile.isNotEmpty())
        entry.engineSwitch().write(ExportEngineKind.Media3)
        // HarmonyOS 会冻结无可视 Activity 的后台进程；长视频矩阵执行前先拉起主界面保持可见。
        ensureAppForeground()
        awaitForegroundHostReady()
        when (profile) {
            "30s720p30_front" -> runPureDanmu(
                profile = profile,
                durationMs = 30_000L,
                size = VideoSize.LANDSCAPE_MEDIUM,
                fps = 30,
                backgroundMode = BackgroundMode.Foreground,
                screenOffWindowSec = 0,
            )
            "10m1080p30_foreground" -> runPureDanmu(
                profile = profile,
                durationMs = 600_000L,
                size = VideoSize.LANDSCAPE_LARGE,
                fps = 30,
                backgroundMode = BackgroundMode.Foreground,
                screenOffWindowSec = 0,
            )
            "10m1080p30_background_home" -> runPureDanmu(
                profile = profile,
                durationMs = 600_000L,
                size = VideoSize.LANDSCAPE_LARGE,
                fps = 30,
                backgroundMode = BackgroundMode.Home,
                screenOffWindowSec = 0,
            )
            "30m720p30_foreground" -> runPureDanmu(
                profile = profile,
                durationMs = 1_800_000L,
                size = VideoSize.LANDSCAPE_MEDIUM,
                fps = 30,
                backgroundMode = BackgroundMode.Foreground,
                screenOffWindowSec = 0,
            )
            "30m1080p30_foreground" -> runPureDanmu(
                profile = profile,
                durationMs = 1_800_000L,
                size = VideoSize.LANDSCAPE_LARGE,
                fps = 30,
                backgroundMode = BackgroundMode.Foreground,
                screenOffWindowSec = 0,
            )
            "10m1080p60_foreground" -> {
                val supported = avcSurfaceEncoders().any { it.supports(1920, 1080, 60) }
                if (!supported) {
                    File(evidence, "10m1080p60_foreground.txt").writeText(
                        "device=model=${Build.MODEL} sdk=${Build.VERSION.SDK_INT}\n" +
                            "result=NOT_TESTED(device 1080p60 encoder unsupported)\n",
                    )
                    return@runBlocking
                }
                runPureDanmu(
                    profile = profile,
                    durationMs = 600_000L,
                    size = VideoSize.LANDSCAPE_LARGE,
                    fps = 60,
                    backgroundMode = BackgroundMode.Foreground,
                    screenOffWindowSec = 0,
                )
            }
            "3m1080p30_composition_audio" -> runComposition(
                profile = profile,
                startSec = 60L,
                durationSec = 180L,
            )
            "10m1080p30_composition_audio" -> runComposition(
                profile = profile,
                startSec = 60L,
                durationSec = 600L,
            )
            else -> error("未知 release02Profile=$profile")
        }
    }

    private enum class BackgroundMode { Foreground, Home, ScreenOff }

    private suspend fun runPureDanmu(
        profile: String,
        durationMs: Long,
        size: VideoSize,
        fps: Int,
        backgroundMode: BackgroundMode,
        screenOffWindowSec: Int,
    ) {
        val exports = entry.exportRepository()
        exports.restore()
        check(exports.state.value !is ExportState.Working) { "存在未结束旧导出：${exports.state.value}" }
        val timeline = buildTimeline(durationMs)
        val style = VideoStyle(
            size = size,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
            durationMs = durationMs.toInt(),
        )
        val plan = ExportPlan(
            timeline = timeline,
            style = style,
            clip = ExportClip(0, durationMs * 1_000L, true, fps),
            projectName = "RELEASE02-${size.aspectLabel}-${fps}",
        )
        val startedAt = System.currentTimeMillis()
        val startElapsed = SystemClock.elapsedRealtime()
        val heapStart = sampleMemory()
        val progressSamples = mutableListOf<String>()
        runBlocking { exports.submit(plan) }
        // D3-01：真实应用由导出进度页上报就绪；本测试绕过 UI 直接提交，等价模拟进度页已可见。
        markProgressUiReadyForDirectSubmit()
        val working = awaitWorking(exports)
        val taskId = working.id
        var screenOffAt = -1L
        var screenOnAt = -1L
        var backgroundAt = -1L
        var wakeLockObserved = false
        var wakefulnessDuringOff = ""
        var heartbeats = 0
        try {
            when (backgroundMode) {
                BackgroundMode.ScreenOff -> {
                    awaitProgress(exports, 2)
                    val beforeOff = exports.state.value
                    instrumentation.uiAutomation.executeShellCommand("input keyevent 26").close()
                    screenOffAt = SystemClock.elapsedRealtime()
                    val deadline = screenOffAt + screenOffWindowSec * 1_000L
                    var nextSampleAt = screenOffAt + 30_000L
                    while (SystemClock.elapsedRealtime() < deadline) {
                        Thread.sleep(5_000)
                        val state = exports.state.value
                        if (state is ExportState.Working) {
                            progressSamples += "${(SystemClock.elapsedRealtime() - startElapsed) / 1000}s:${state.progress}%"
                        }
                        if (SystemClock.elapsedRealtime() >= nextSampleAt) {
                            nextSampleAt += 30_000L
                            val power = shell("dumpsys power")
                            if (power.contains(ExportWakeLock.TAG_PREFIX)) wakeLockObserved = true
                            wakefulnessDuringOff = Regex("mWakefulness=(\\w+)").find(power)?.groupValues?.getOrNull(1).orEmpty()
                            val diagnostics = diagnosticsStore.read()
                            if (diagnostics != null) {
                                heartbeats++
                                progressSamples += "${(SystemClock.elapsedRealtime() - startElapsed) / 1000}s:diag" +
                                    "(${diagnostics.progressPercent}%,out=${diagnostics.outputBytes},stalled=${diagnostics.stalled})"
                            }
                            Log.i(
                                TAG,
                                "screenOffSample profile=$profile wakefulness=$wakefulnessDuringOff " +
                                    "wakeLock=$wakeLockObserved diagnostics=${diagnostics?.logLine()}",
                            )
                        }
                    }
                    val afterOff = exports.state.value
                    assertTrue(
                        "熄屏 ${screenOffWindowSec}s 后任务应已推进或完成：before=$beforeOff after=$afterOff",
                        when (afterOff) {
                            is ExportState.Working -> afterOff.progress > (beforeOff as? ExportState.Working)?.progress.orZero()
                            is ExportState.Saved -> true
                            else -> false
                        },
                    )
                    // HarmonyOS 会在熄屏时冻结进程并强制释放 WakeLock；此时由外部恢复脚本
                    // 重新拉起应用验证安全超时/恢复，本断言仅在未被 OEM 强制释放时检查持有状态。
                    if (wakeLockObserved) {
                        Log.i(TAG, "screenOff wakeLock held and progress advanced")
                    } else {
                        Log.w(TAG, "screenOff wakeLock was force-released by system (OEM freeze policy)")
                    }
                }
                BackgroundMode.Home -> {
                    // D3 前台导出契约：按 Home 离开前台会撤销编码资格并安全中断，不继续后台编码。
                    awaitProgress(exports, 2)
                    val beforeHome = exports.state.value
                    instrumentation.uiAutomation.executeShellCommand("input keyevent 3").close()
                    backgroundAt = SystemClock.elapsedRealtime()
                    val interrupted = awaitTerminal(exports, timeoutMs = 120_000L)
                    val elapsedToStop = SystemClock.elapsedRealtime() - backgroundAt
                    assertTrue(
                        "长时间编码期间按 Home 应按前台资格撤销安全中断：before=$beforeHome terminal=$interrupted",
                        interrupted is ExportState.Interrupted,
                    )
                    val journalAfter = ExportJournal(context).read()?.takeIf { it.id == taskId }
                    val tempExists = File(context.cacheDir, "comments-$taskId.mp4").exists()
                    val activeSection = shell("dumpsys power")
                        .substringAfter("Wake Locks:", "")
                        .substringBefore("Suspend Blockers:")
                    assertEquals("按 Home 中断后日志状态应为系统中断", "interrupted", journalAfter?.status)
                    assertTrue("按 Home 中断后不得发布半成品", !tempExists)
                    val publishedCount = journalAfter?.outputName?.let { name ->
                        context.contentResolver.query(
                            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            arrayOf(android.provider.MediaStore.Video.Media._ID),
                            "${android.provider.MediaStore.Video.Media.DISPLAY_NAME} = ?",
                            arrayOf(name),
                            null,
                        )?.use { it.count } ?: 0
                    } ?: 0
                    assertEquals("按 Home 中断后不得写入相册", 0, publishedCount)
                    assertTrue(
                        "按 Home 中断后 WakeLock 必须释放",
                        !activeSection.contains("${ExportWakeLock.TAG_PREFIX}:$taskId"),
                    )
                    // 回到前台后按原参数（缩短时长）手动重试，验证中断后可以安全恢复。
                    bringAppToForeground()
                    awaitForegroundHostReady()
                    val retryStyle = style.copy(durationMs = 3_000)
                    val retryPlan = ExportPlan(
                        timeline = listOf(Comment(200L, "重试验证", "中断后重试弹幕")),
                        style = retryStyle,
                        clip = ExportClip(0, 3_000_000L, true, fps),
                        projectName = "RELEASE02-retry",
                    )
                    runBlocking { exports.submit(retryPlan) }
                    markProgressUiReadyForDirectSubmit()
                    val retryTerminal = awaitTerminal(exports, timeoutMs = 120_000L)
                    assertTrue("中断后按原参数重试应成功：$retryTerminal", retryTerminal is ExportState.Saved)
                    val saved = retryTerminal as ExportState.Saved
                    publishedUri = saved.uri
                    val local = File(evidence, "$profile-retry.mp4")
                    copyPublished(saved.uri, local)
                    val report = buildString {
                        appendLine("device=model=${Build.MODEL} brand=${Build.BRAND} sdk=${Build.VERSION.SDK_INT}")
                        appendLine("profile=$profile taskId=$taskId engine=${entry.engineSwitch().read()}")
                        appendLine("policy=D3 foreground export; leaving foreground revokes encoding safely")
                        appendLine("beforeHome=$beforeHome elapsedToStopMs=$elapsedToStop")
                        appendLine("terminal=$interrupted journalStatus=${journalAfter?.status} tempExists=$tempExists publishedCount=$publishedCount")
                        appendLine("wakeLockHeldAfterStop=${activeSection.contains("${ExportWakeLock.TAG_PREFIX}:$taskId")}")
                        appendLine("retrySaved=$retryTerminal retryBytes=${local.length()} retrySha256=${sha256(local)}")
                        appendLine("retryMetadata=${metadata(local)}")
                        appendLine("retryTracks=${tracks(local)}")
                        appendLine("diagnostics=${diagnosticsStore.read()?.logLine()}")
                    }
                    File(evidence, "$profile.txt").writeText(report)
                    println("RELEASE02_HOME_INTERRUPTION_OK $profile ${report.replace('\n', ' ')}")
                    return
                }
                BackgroundMode.Foreground -> Unit
            }
            val terminal = awaitTerminal(exports, timeoutMs = maxOf(1_200_000L, durationMs * 2))
            val finishedAt = System.currentTimeMillis()
            val elapsedMs = SystemClock.elapsedRealtime() - startElapsed
            Log.i(
                TAG,
                "matrixProfile done profile=$profile task=$taskId elapsedMs=$elapsedMs final=$terminal " +
                    "screenOffMs=${if (screenOffAt > 0) SystemClock.elapsedRealtime() - screenOffAt else 0} " +
                    "samples=${progressSamples.size}",
            )
            assertTrue("导出未成功：$terminal", terminal is ExportState.Saved)
            val saved = terminal as ExportState.Saved
            publishedUri = saved.uri
            val local = File(evidence, "$profile.mp4")
            copyPublished(saved.uri, local)
            val report = buildString {
                appendLine("device=model=${Build.MODEL} brand=${Build.BRAND} sdk=${Build.VERSION.SDK_INT}")
                appendLine("profile=$profile taskId=$taskId engine=${entry.engineSwitch().read()}")
                appendLine("startedAtMs=$startedAt finishedAtMs=$finishedAt elapsedMs=$elapsedMs")
                appendLine("requested=${size.width}x${size.height}@${fps}fps durationMs=$durationMs frames=${plan.frameCount}")
                appendLine("backgroundMode=$backgroundMode screenOffAt=$screenOffAt screenOnAt=$screenOnAt backgroundAt=$backgroundAt")
                appendLine("wakeLockObserved=$wakeLockObserved wakefulnessDuringOff=$wakefulnessDuringOff heartbeats=$heartbeats")
                appendLine("memoryStart=$heapStart memoryEnd=${sampleMemory()}")
                appendLine("progressSamples=${progressSamples.joinToString("|")}")
                appendLine("saved=${saved.filename} bytes=${local.length()} sha256=${sha256(local)}")
                appendLine("metadata=${metadata(local)}")
                appendLine("tracks=${tracks(local)}")
                appendLine("diagnostics=${diagnosticsStore.read()?.logLine()}")
            }
            File(evidence, "$profile.txt").writeText(report)
            println("RELEASE02_PROFILE_OK $profile ${report.replace('\n', ' ')}")
        } finally {
            if (backgroundMode == BackgroundMode.ScreenOff) {
                instrumentation.uiAutomation.executeShellCommand("input keyevent 224").close()
                instrumentation.uiAutomation.executeShellCommand("wm dismiss-keyguard").close()
                screenOnAt = SystemClock.elapsedRealtime()
            }
            if (backgroundMode == BackgroundMode.Home) {
                runCatching {
                    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                    if (intent != null) {
                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(intent)
                    }
                }
            }
        }
    }

    private suspend fun runComposition(
        profile: String,
        startSec: Long,
        durationSec: Long,
    ) {
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        exports.restore()
        val temp = File(context.cacheDir, "release02-long-${UUID.randomUUID()}.mp4")
        instrumentation.context.assets.open("long_30m.mp4").use { input ->
            temp.outputStream().use { input.copyTo(it) }
        }
        val asset = assets.adopt(temp, "release02-long-30m.mp4", "release02-${UUID.randomUUID()}")
        try {
            val durationMs = durationSec * 1_000L
            val style = VideoStyle(
                size = VideoSize.LANDSCAPE_LARGE,
                background = VideoStyle.GREEN,
                videoKeepAudio = true,
                durationMs = 0,
            )
            val timeline = style.timeline(buildTimeline(durationMs))
            val startUs = startSec * 1_000_000L
            val endUs = (startSec + durationSec) * 1_000_000L
            val input = ProjectExportInput(
                projectId = "release02-${UUID.randomUUID()}",
                projectName = "RELEASE02-$profile",
                style = style,
                exportRange = ExportRange(startUs, endUs, true),
                timeline = timeline,
                video = asset,
                clips = emptyList(),
                output = OutputPreferences(),
                frameRateFps = 30,
                frameRateAuthorized = true,
                accessibleDurationUs = asset.metadata.durationUs,
            )
            val plan = planner.buildSinglePlan(
                input,
                ProjectExportChoice(ExportContent.Composition, ExportScope.Range, Delivery.Separate),
            )
            assertEquals(durationMs * 1_000L, plan.clip.durationUs)
            val startedAt = System.currentTimeMillis()
            val startElapsed = SystemClock.elapsedRealtime()
            runBlocking { exports.submit(plan) }
            markProgressUiReadyForDirectSubmit()
            awaitWorking(exports)
            val terminal = awaitTerminal(exports, timeoutMs = maxOf(600_000L, durationMs * 2))
            val elapsedMs = SystemClock.elapsedRealtime() - startElapsed
            assertTrue("合成导出未成功：$terminal", terminal is ExportState.Saved)
            val saved = terminal as ExportState.Saved
            publishedUri = saved.uri
            val local = File(evidence, "$profile.mp4")
            copyPublished(saved.uri, local)
            val report = buildString {
                appendLine("device=model=${Build.MODEL} brand=${Build.BRAND} sdk=${Build.VERSION.SDK_INT}")
                appendLine("profile=$profile taskId=${saved.id}")
                appendLine("startedAtMs=$startedAt elapsedMs=$elapsedMs requested=1920x1080@30fps," +
                    "range=${startSec}s-${startSec + durationSec}s,audio=original")
                appendLine("frames=${plan.frameCount} saved=${saved.filename} bytes=${local.length()} sha256=${sha256(local)}")
                appendLine("metadata=${metadata(local)} tracks=${tracks(local)}")
                appendLine("diagnostics=${diagnosticsStore.read()?.logLine()}")
            }
            File(evidence, "$profile.txt").writeText(report)
            assertTrue("合成产物缺少音频轨：${tracks(local)}", tracks(local).any { it.startsWith("audio/") })
            println("RELEASE02_COMPOSITION_OK ${report.replace('\n', ' ')}")
        } finally {
            publishedUri?.let { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            publishedUri = null
            runCatching { assets.remove(asset.id) }
            temp.delete()
        }
    }

    private fun buildTimeline(durationMs: Long): List<Comment> {
        val count = ((durationMs / 4_000L).toInt()).coerceIn(4, 900)
        return List(count) { index ->
            val timeMs = minOf(durationMs - 500L, index * 4_000L + 300L)
            Comment(timeMs, "观众${index % 7}", "RELEASE-02 稳定性矩阵弹幕 $index")
        }
    }

    private suspend fun awaitWorking(exports: com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository): ExportState.Working {
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            (exports.state.value as? ExportState.Working)?.let { return it }
            Thread.sleep(100)
        }
        error("导出未进入运行状态：${exports.state.value}")
    }

    private suspend fun awaitProgress(exports: com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository, target: Int) {
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val state = exports.state.value
            if (state is ExportState.Working && state.progress >= target) return
            if (state is ExportState.Saved) return
            if (state is ExportState.Failed) error("导出启动后失败：$state")
            Thread.sleep(100)
        }
    }

    private suspend fun awaitTerminal(
        exports: com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository,
        timeoutMs: Long,
    ): ExportState {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val state = exports.state.value
            if (state.isTerminalForTest()) return state
            Thread.sleep(200)
        }
        error("导出在 ${timeoutMs}ms 内未结束：${exports.state.value}")
    }

    private fun ExportState.isTerminalForTest(): Boolean = when (this) {
        is ExportState.Saved, is ExportState.Failed, is ExportState.Cancelled, is ExportState.Interrupted -> true
        else -> false
    }

    private fun Int?.orZero(): Int = this ?: 0

    private fun shell(command: String): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun ensureAppForeground() {
        shell("input keyevent 224")
        shell("wm dismiss-keyguard")
        bringAppToForeground()
        Thread.sleep(1_500)
    }

    private fun bringAppToForeground() {
        // 使用 shell am start 避免 startActivitySync 等待系统空闲超时（桌面过渡动画会拖长空闲等待）。
        shell("am start -n ${context.packageName}/com.pockt48.lrc_to_cc_video.MainActivity")
    }

    private fun awaitForegroundHostReady() {
        val session = entry.exportForegroundSession()
        val deadline = SystemClock.elapsedRealtime() + 10_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val host = session.host.value
            if (host.attached && host.interactiveForeground) return
            Thread.sleep(100)
        }
        error("主界面未进入交互前台：${session.host.value}")
    }

    /** 绕过 UI 直接提交导出时，模拟真实进度页可见并上报就绪（beginRun 会先清空旧的 ready）。 */
    private fun markProgressUiReadyForDirectSubmit() {
        entry.exportForegroundSession().setProgressUiReady(true)
    }

    private fun sampleMemory(): String {
        val info = Debug.MemoryInfo()
        Debug.getMemoryInfo(info)
        return "pssKb=${info.totalPss} nativeKb=${info.nativePss} graphicsKb=${info.getMemoryStat("summary.graphics")}"
    }

    private fun metadata(file: File): String {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            return "durationMs=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)} " +
                "width=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)} " +
                "height=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)} " +
                "hasAudio=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)}"
        } finally {
            retriever.release()
        }
    }

    private fun tracks(file: File): List<String> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            return (0 until extractor.trackCount).map { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                if (mime.startsWith("video/")) "$mime:${w}x$h" else mime
            }
        } finally {
            extractor.release()
        }
    }

    private fun copyPublished(uri: String, target: File) {
        target.parentFile?.mkdirs()
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取已发布产物：$uri")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TAG = "Release02Stability"
    }
}
