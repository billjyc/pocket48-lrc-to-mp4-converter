package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegRemuxer
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetFiles
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetStore
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P2-01 H10：下载进程被真实强制终止（adb am force-stop）后的恢复。
 *
 * 两阶段由 `run-real-hls-device.sh` 驱动：
 * 1) `h10Stage1StartPartialAndWaitForKill` 只下载前 3 个真实分片并写入 ready 标记，等待外部强杀；
 * 2) 进程被强杀后，`h10Stage2ResumeAfterProcessDeath` 在全新进程里读取真实 journal/分片目录，
 *    验证恢复为 Interrupted、只重下剩余分片、完成真实 FfmpegRemuxer 转封装并登记素材。
 */
@RunWith(AndroidJUnit4::class)
class RealHlsProcessDeathDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val journal = ReplayDownloadJournal(context)
    private val files = ReplayDownloadFiles(context)
    private val assets = VideoAssetStore(context, VideoMetadataReader(context), VideoAssetFiles(context))
    private val remuxer = FfmpegRemuxer(FfmpegEngine(), Mp4Probe())
    private val server = DeviceHlsHttpServer()
    private val args = InstrumentationRegistry.getArguments()
    private val stage = args.getString("d304H10Stage").orEmpty()
    private val fixtureRoot = File(
        args.getString("d304RealHlsDir")
            ?: File(context.getExternalFilesDir(null), "d304-real-hls").absolutePath,
    )
    private val stateDir = File(context.getExternalFilesDir(null), "d304-real-hls-state").apply { mkdirs() }
    private val outputDir = File(context.getExternalFilesDir(null), "d304-real-hls-out").apply { mkdirs() }
    private val readyMarker = File(stateDir, "h10-ready.txt")
    private val liveId = "d304-real-h10"

    @Before
    fun setUp(): Unit = runBlocking {
        server.resetCounters()
        if (stage == "start") {
            files.deleteTask("replay-$liveId")
            journal.clear()
            runCatching { readyMarker.delete() }
        }
    }

    @After
    fun tearDown(): Unit = runBlocking {
        server.close()
        if (stage == "resume") {
            files.deleteTask("replay-$liveId")
            journal.read()?.assetId?.takeIf { it.isNotBlank() }?.let { runCatching { assets.remove(it) } }
            runCatching { journal.clear() }
            runCatching { readyMarker.delete() }
        }
    }

    private data class FixtureSet(
        val dir: File,
        val playlistText: String,
        val segmentNames: List<String>,
        val props: Map<String, String>,
    ) {
        val expectedDurationUs: Long get() = props.getValue("duration_seconds").toLong() * 1_000_000L
        val width: Int get() = props.getValue("width").toInt()
        val height: Int get() = props.getValue("height").toInt()
        fun bytes(name: String): ByteArray = File(dir, name).readBytes()
    }

    private fun fixture(): FixtureSet {
        val dir = File(fixtureRoot, "a_720p30_30s")
        val playlist = File(dir, "index.m3u8")
        assumeTrue("真实 HLS 夹具缺失：${playlist.absolutePath}", playlist.isFile)
        val props = File(dir, "info.properties").readLines()
            .filter { it.contains('=') }
            .associate { line ->
                val split = line.split('=', limit = 2)
                split[0].trim() to split[1].trim()
            }
        val text = playlist.readText()
        val names = text.lines().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.substringBefore('?').substringAfterLast('/') }
        return FixtureSet(dir, text, names, props)
    }

    private fun playlistPath() = "/vod/live/$liveId/index.m3u8"

    private fun segmentPath(name: String) = "/vod/live/$liveId/$name"

    private fun coordinator() = ReplayDownloadCoordinator(
        journal = journal,
        files = files,
        remuxer = remuxer,
        assets = assets,
        client = deviceTestHlsClient(server, 5_000L),
    )

    private fun source() = ReplayMediaSource(
        liveId = liveId,
        playlistUrl = "https://idol-vod.48.cn/vod/live/$liveId/index.m3u8",
        title = "真实 HLS 进程强杀",
        streamerName = "测试主播",
        startedAtMs = 0L,
    )

    private fun installHandler(fixture: FixtureSet, delayFromIndex: Int?, delayMs: Long) {
        val byIndex = fixture.segmentNames.withIndex().associate { it.value to it.index }
        val prefix = segmentPath("")
        server.handler = { request ->
            when {
                request.path == playlistPath() -> DeviceHlsHttpServer.Response(
                    body = fixture.playlistText.toByteArray(),
                    contentType = "application/vnd.apple.mpegurl",
                )
                request.path.startsWith(prefix) && request.path.endsWith(".ts") -> {
                    val name = request.path.substringAfterLast('/')
                    val index = byIndex[name]
                    if (index == null) {
                        DeviceHlsHttpServer.Response(status = 404)
                    } else {
                        DeviceHlsHttpServer.Response(
                            body = fixture.bytes(name),
                            contentType = "video/mp2t",
                            delayMs = if (delayFromIndex != null && index >= delayFromIndex) delayMs else 0L,
                        )
                    }
                }
                else -> DeviceHlsHttpServer.Response(status = 404)
            }
        }
    }

    @Test
    fun h10Stage1StartPartialAndWaitForKill(): Unit = runBlocking {
        assumeTrue("仅在两阶段脚本 start 阶段执行", stage == "start")
        val fixture = fixture()
        // 前 3 段立即完成，之后的分片挂起等待外部强杀。
        installHandler(fixture, delayFromIndex = 3, delayMs = 60_000L)
        val coordinator = coordinator()
        val source = source()
        val taskId = coordinator.taskId(liveId)
        coordinator.submit(source) {}
        val job = launch(Dispatchers.IO) { runCatching { coordinator.execute(taskId) } }
        val deadline = System.currentTimeMillis() + 30_000L
        while (System.currentTimeMillis() < deadline) {
            val completed = files.segmentsDirectory(taskId)
                .listFiles { file -> file.isFile && file.name.endsWith(".ts") }?.size ?: 0
            val proofs = ReplaySegmentManifest.decode(journal.read()?.segmentManifest).size
            if (completed >= 3 && proofs >= 3) break
            delay(100)
        }
        val completedFiles = files.segmentsDirectory(taskId)
            .listFiles { file -> file.isFile && file.name.endsWith(".ts") }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()
        assertEquals("强杀前应完成 3 个分片", listOf("0.ts", "1.ts", "2.ts"), completedFiles)
        assertEquals(3, ReplaySegmentManifest.decode(journal.read()?.segmentManifest).size)
        assertEquals(ReplayDownloadJournal.ACTIVE, journal.read()?.status)
        readyMarker.writeText("taskId=$taskId\nsegments=${completedFiles.joinToString(",")}\n")
        println("REAL_HLS_H10 ready marker=${readyMarker.absolutePath} segments=$completedFiles")
        // 等待脚本执行 adb am force-stop；未被强杀时在超时后主动失败，避免无限挂起。
        val waitDeadline = System.currentTimeMillis() + 60_000L
        while (System.currentTimeMillis() < waitDeadline && job.isActive) {
            delay(200)
        }
        job.cancel()
        throw AssertionError("未检测到外部强杀，H10 start 阶段超时")
    }

    @Test
    fun h10Stage2ResumeAfterProcessDeath() = runBlocking {
        assumeTrue("仅在两阶段脚本 resume 阶段执行", stage == "resume")
        val fixture = fixture()
        val taskId = "replay-$liveId"
        assertEquals(ReplayDownloadJournal.ACTIVE, journal.read()?.status)
        val surviving = files.segmentsDirectory(taskId)
            .listFiles { file -> file.isFile && file.name.endsWith(".ts") }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()
        assertEquals("强杀后应保留前 3 个真实分片", listOf("0.ts", "1.ts", "2.ts"), surviving)

        val coordinator = coordinator()
        coordinator.restore()
        val restored = coordinator.state.value
        assertTrue("重启恢复应为可续传 Interrupted：$restored", restored is ReplayDownloadState.Interrupted)
        assertTrue((restored as ReplayDownloadState.Interrupted).resumable)
        val check = coordinator.checkResumable(taskId, liveId)
        assertEquals("权威记录与分片证明应支持续传", ReplayResumeStatus.Available, check.status)

        server.resetCounters()
        installHandler(fixture, delayFromIndex = null, delayMs = 0L)
        val source = source()
        val starts = mutableListOf<String>()
        coordinator.submit(source) { starts += it }
        assertEquals(listOf(taskId), starts)
        val state = coordinator.execute(taskId)
        assertTrue("进程强杀恢复后应完成下载转封装：$state", state is ReplayDownloadState.Saved)
        val saved = state as ReplayDownloadState.Saved
        val asset = requireNotNull(assets.verify(saved.assetId))
        val output = File((asset.access as VideoAssetAccess.File).path)
        assertTrue(output.isFile)
        val probe = Mp4Probe().describe(output)
        assertEquals("video/avc", probe.videoMime)
        assertEquals("audio/mp4a-latm", probe.audioMime)
        assertTrue(abs(probe.durationUs - fixture.expectedDurationUs) <= 1_500_000L)
        assertEquals(fixture.width, asset.metadata.displayWidth)
        assertEquals(fixture.height, asset.metadata.displayHeight)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(output.absolutePath)
            assertEquals(
                fixture.height.toString(),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT),
            )
        } finally {
            retriever.release()
        }
        val target = File(outputDir, "h10_process_death_resume.mp4")
        output.copyTo(target, overwrite = true)
        println("REAL_HLS_OUTPUT name=h10_process_death_resume.mp4 path=${target.absolutePath} bytes=${target.length()}")

        val requested = server.requests.filter { it.path.endsWith(".ts") }
            .mapNotNull { request ->
                val name = request.path.substringAfterLast('/')
                fixture.segmentNames.indexOf(name).takeIf { it >= 0 }
            }
            .toSet()
        assertEquals(
            "强杀恢复后只应请求剩余分片，已确认分片零请求复用",
            (3 until fixture.segmentNames.size).toSet(),
            requested,
        )
        listOf(0, 1, 2).forEach { index ->
            assertEquals(
                "已确认分片 $index 不得重下",
                0,
                server.count(segmentPath(fixture.segmentNames[index])),
            )
        }
        assertEquals(ReplayDownloadJournal.SAVED, journal.read()?.status)
        assertFalse(files.workDirectory(taskId).exists())
        println(
            "REAL_HLS_STATS h10 recovered=true reused=3 " +
                "redownloaded=${fixture.segmentNames.size - 3} httpRequests=${server.requests.size} " +
                "bytes=${server.bytesServed} outputBytes=${output.length()}",
        )
    }
}
