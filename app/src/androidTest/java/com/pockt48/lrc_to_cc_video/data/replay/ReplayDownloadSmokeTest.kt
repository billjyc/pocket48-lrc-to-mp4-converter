package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegRemuxer
import com.pockt48.lrc_to_cc_video.data.replay.hls.HlsMediaPlaylist
import com.pockt48.lrc_to_cc_video.data.replay.hls.fetchText
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetFiles
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetStore
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 下载层真机冒烟：真实 `getLiveOne` → HLS 分片下载 → 拼接 → FFmpeg remux → 素材登记。
 *
 * 用真实回放跑，不用本地假数据：只有这样才能验证分片并发、断点续传与真实字节进度。
 * 依赖网络，属于验收测试而非 CI 单测。
 *
 * 运行：
 * ```
 * adb shell am instrument -w -r \
 *   -e class com.pockt48.lrc_to_cc_video.data.replay.ReplayDownloadSmokeTest \
 *   com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 */
@RunWith(AndroidJUnit4::class)
class ReplayDownloadSmokeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val client = OkHttpClient.Builder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val files = ReplayDownloadFiles(context)
    private val journal = ReplayDownloadJournal(context)
    private val assets = VideoAssetStore(context, VideoMetadataReader(context), VideoAssetFiles(context))
    private val coordinator = ReplayDownloadCoordinator(
        journal = journal,
        files = files,
        remuxer = FfmpegRemuxer(FfmpegEngine(), Mp4Probe()),
        assets = assets,
        client = client,
    )
    private val resolver = ReplaySourceResolver(client)

    @After
    fun cleanUp(): Unit = runBlocking {
        files.deleteTask(coordinator.taskId(LIVE_ID))
        journal.read()?.assetId?.takeIf(String::isNotBlank)?.let { assets.remove(it) }
    }

    @Test
    fun duplicateSubmitOfSameReplayJoinsInFlightTask(): Unit = runBlocking {
        val id = coordinator.taskId(LIVE_ID)
        val source = ReplayMediaSource(
            liveId = LIVE_ID,
            playlistUrl = "https://idol-vod.48.cn/fake.m3u8",
            title = "标题",
            streamerName = "主播",
            startedAtMs = 0L,
        )
        val started = mutableListOf<String>()
        coordinator.submit(source) { started += it }
        coordinator.submit(source) { started += it }
        assertEquals("同一回放的在途提交应合并为一次下载", listOf(id), started)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)
        coordinator.complete(id, ReplayDownloadState.Cancelled(id))
    }

    @Test(timeout = 900_000)
    fun downloadsReplayEndToEndAndRegistersAsset(): Unit = runBlocking {
        val source = resolver.resolve(LIVE_ID)
        println("SOURCE liveId=${source.liveId} title=${source.title} playlist=${source.playlistUrl}")
        val expected = HlsMediaPlaylist.parse(
            client.fetchText(Request.Builder().url(source.playlistUrl).build(), 512 * 1024),
            source.playlistUrl,
        )
        println("PLAYLIST segments=${expected.segments.size} durationMs=${expected.totalDurationMs}")

        val startedAt = System.currentTimeMillis()
        coordinator.submit(source) { }
        var sawDownloading = false
        var maxBytes = 0L
        val state = coordinator.execute(coordinator.taskId(LIVE_ID)) { progress ->
            if (progress.stage == ReplayDownloadStage.Downloading) {
                sawDownloading = true
                maxBytes = maxOf(maxBytes, progress.downloadedBytes)
            }
        }
        val elapsedMs = System.currentTimeMillis() - startedAt
        println("RESULT state=$state elapsedMs=$elapsedMs maxProgressBytes=$maxBytes")
        assertTrue("下载阶段必须上报过真实字节进度", sawDownloading && maxBytes > 0L)

        assertTrue("下载应成功，实际：$state", state is ReplayDownloadState.Saved)
        val saved = state as ReplayDownloadState.Saved
        println("SAVED assetId=${saved.assetId} name=${saved.displayName} bytes=${saved.bytes}")

        val asset = requireNotNull(assets.verify(saved.assetId)) { "素材应已登记" }
        val access = asset.access as? VideoAssetAccess.File
        val output = access?.let { File(it.path) }
        assertTrue("登记文件应存在", output != null && output.isFile)
        println("OUTPUT path=${output!!.absolutePath} bytes=${output.length()} sourceId=${asset.sourceId}")

        assertEquals("replay:$LIVE_ID", asset.sourceId)
        val driftMs = abs(asset.metadata.durationUs / 1_000 - expected.totalDurationMs)
        println("DURATION driftMs=$driftMs")
        assertTrue("输出时长应与播放列表一致（实差 ${driftMs}ms）", driftMs <= 5_000)

        val record = journal.read()
        assertEquals(ReplayDownloadJournal.SAVED, record?.status)
        assertEquals(saved.assetId, record?.assetId)
        assertTrue("成功后工作目录应已清理", !files.workDirectory(coordinator.taskId(LIVE_ID)).exists())
        assertTrue("产物应大于 1MB", output.length() > 1024 * 1024)
    }

    @Test(timeout = 300_000)
    fun cancelKeepsSegmentsForResume(): Unit = runBlocking {
        val source = resolver.resolve(LIVE_ID)
        val id = coordinator.taskId(LIVE_ID)
        coordinator.submit(source) { }
        val job = launch(Dispatchers.IO) {
            runCatching { coordinator.execute(id) }
        }
        val deadline = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < deadline) {
            val downloaded = files.segmentsDirectory(id).listFiles()?.count { it.name.endsWith(".ts") } ?: 0
            if (downloaded >= 2) break
            delay(200)
        }
        job.cancel()
        job.join()
        val segments = files.segmentsDirectory(id).listFiles()?.count { it.name.endsWith(".ts") } ?: 0
        println("CANCEL segments=$segments joined=${files.joinedFile(id).exists()} state=${coordinator.state.value}")
        assertTrue("取消前应已落盘若干分片", segments >= 2)
        assertTrue("取消后不应留下拼接产物", !files.joinedFile(id).exists())
        assertTrue("取消后不应留下 remux 产物", !files.outputFile(id).exists())
        assertTrue(coordinator.state.value is ReplayDownloadState.Cancelled)
        assertEquals(ReplayDownloadJournal.CANCELLED, journal.read()?.status)
        // 分片保留即代表可续传：再次执行时 ReplaySegmentDownloader 会跳过已有分片。
        assertTrue(files.segmentsDirectory(id).isDirectory)
    }

    @Test(timeout = 600_000)
    fun resumeAfterCancelReusesDownloadedSegments(): Unit = runBlocking {
        val source = resolver.resolve(LIVE_ID)
        val id = coordinator.taskId(LIVE_ID)
        coordinator.submit(source) { }
        val first = launch(Dispatchers.IO) { runCatching { coordinator.execute(id) } }
        val deadline = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < deadline) {
            val downloaded = files.segmentsDirectory(id).listFiles()?.count { it.name.endsWith(".ts") } ?: 0
            if (downloaded >= 2) break
            delay(200)
        }
        first.cancel()
        first.join()
        val keptBytes = files.segmentsDirectory(id).listFiles()?.sumOf { it.length() } ?: 0L
        val keptCount = files.segmentsDirectory(id).listFiles()?.count { it.name.endsWith(".ts") } ?: 0
        println("RESUME keptSegments=$keptCount keptBytes=$keptBytes")

        coordinator.submit(source) { }
        var firstDownloadingBytes = -1L
        var maxBytes = 0L
        val state = coordinator.execute(id) { progress ->
            if (progress.stage == ReplayDownloadStage.Downloading) {
                if (firstDownloadingBytes < 0L) firstDownloadingBytes = progress.downloadedBytes
                maxBytes = maxOf(maxBytes, progress.downloadedBytes)
            }
        }
        println("RESUME state=$state firstProgressBytes=$firstDownloadingBytes maxBytes=$maxBytes")
        assertTrue("续传首个进度应直接从已有分片起算，实际 $firstDownloadingBytes / 已保留 $keptBytes", firstDownloadingBytes >= keptBytes)
        assertTrue("续传后应完整下载", maxBytes >= keptBytes)
        assertTrue("续传应最终成功：$state", state is ReplayDownloadState.Saved)
    }

    private companion object {
        /** 真实回放：BEJ48-温舒涵，73 段 / 423.2s。 */
        const val LIVE_ID = "1337961670523031552"
    }
}
