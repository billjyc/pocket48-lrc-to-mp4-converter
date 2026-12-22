package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.ExportJournal
import com.pockt48.lrc_to_cc_video.data.replay.hls.HlsMediaPlaylist
import com.pockt48.lrc_to_cc_video.data.replay.hls.ReplaySegmentDownloader
import com.pockt48.lrc_to_cc_video.data.replay.hls.SegmentProgressTracker
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegRemuxer
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetFiles
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetStore
import com.pockt48.lrc_to_cc_video.data.video.VideoMetadataReader
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayerStatus
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P2-01：真实可解码 HLS 媒体端到端设备验收（FFmpeg 生成真实 m3u8 + MPEG-TS）。
 *
 * 链路：真实 HLS 分片 → 设备本地 HTTP 服务 → 生产 HlsMediaPlaylist 解析 →
 * ReplaySegmentDownloader → 生产 FfmpegRemuxer（stream copy + Mp4Probe 校验）→
 * 生产 VideoAssetStore.adopt 登记 → ExoVideoPlayer 预览 / ExportService 实际导出。
 *
 * 夹具目录由 `generate-real-hls-fixtures.sh` 生成并推送到
 * 应用外部目录 `Android/data/<package>/files/d304-real-hls`；不在仓库提交大体积媒体。
 * 运行前：
 *   PUSH_DEVICE=1 PACKAGE=com.pockt48.lrc_to_cc_video.debug \
 *     bash docs/management/d3-04/scripts/generate-real-hls-fixtures.sh
 * 运行：
 *   adb shell am instrument -w -r \
 *     -e class com.pockt48.lrc_to_cc_video.data.replay.RealHlsMediaDeviceTest \
 *     com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class RealHlsMediaDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val journal = ReplayDownloadJournal(context)
    private val files = ReplayDownloadFiles(context)
    private val assets = VideoAssetStore(context, VideoMetadataReader(context), VideoAssetFiles(context))
    private val remuxer = FfmpegRemuxer(FfmpegEngine(), Mp4Probe())
    private val server = DeviceHlsHttpServer()
    private val fixtureRoot: File = File(
        InstrumentationRegistry.getArguments().getString("d304RealHlsDir")
            ?: File(context.getExternalFilesDir(null), "d304-real-hls").absolutePath,
    )
    private val outputDir: File = File(context.getExternalFilesDir(null), "d304-real-hls-out").apply { mkdirs() }
    private val createdTasks = mutableSetOf<String>()
    private val createdAssets = mutableSetOf<String>()

    @Before
    fun setUp(): Unit = runBlocking {
        runCatching { journal.clear() }
        server.resetCounters()
    }

    @After
    fun tearDown(): Unit = runBlocking {
        server.close()
        createdTasks.forEach { taskId ->
            runCatching { files.deleteTask(taskId) }
            runCatching { journal.read()?.takeIf { it.id == taskId }?.let { journal.clear() } }
        }
        createdAssets.forEach { assetId -> runCatching { assets.remove(assetId) } }
        createdTasks.clear()
        createdAssets.clear()
    }

    private data class FixtureSet(
        val name: String,
        val dir: File,
        val playlistText: String,
        val segmentNames: List<String>,
        val props: Map<String, String>,
    ) {
        val segmentCount: Int get() = segmentNames.size
        val totalSegmentBytes: Long get() = segmentNames.sumOf { File(dir, it).length() }
        val expectedDurationUs: Long get() = props.getValue("duration_seconds").toLong() * 1_000_000L
        val width: Int get() = props.getValue("width").toInt()
        val height: Int get() = props.getValue("height").toInt()

        fun bytes(name: String): ByteArray = File(dir, name).readBytes()

        fun playlistWithQuery(queryFor: (Int) -> String?): String {
            var index = 0
            return playlistText.lines().joinToString("\n") { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) {
                    raw
                } else {
                    val current = index++
                    val base = line.substringBefore('?')
                    val query = queryFor(current)
                    if (query.isNullOrBlank()) base else "$base?$query"
                }
            }
        }
    }

    private fun fixture(name: String): FixtureSet {
        val dir = File(fixtureRoot, name)
        val playlist = File(dir, "index.m3u8")
        assumeTrue(
            "真实 HLS 夹具缺失：${playlist.absolutePath}；请先运行 generate-real-hls-fixtures.sh 并推送",
            playlist.isFile,
        )
        val props = File(dir, "info.properties").readLines()
            .filter { it.contains('=') }
            .associate { line ->
                val split = line.split('=', limit = 2)
                split[0].trim() to split[1].trim()
            }
        val playlistText = playlist.readText()
        val segmentNames = playlistText.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.substringBefore('?').substringAfterLast('/') }
        return FixtureSet(name, dir, playlistText, segmentNames, props)
    }

    private fun source(liveId: String, playlistUrl: String = playlistUrl(liveId)) = ReplayMediaSource(
        liveId = liveId,
        playlistUrl = playlistUrl,
        title = "真实 HLS $liveId",
        streamerName = "测试主播",
        startedAtMs = 0L,
    )

    private fun playlistUrl(liveId: String) = "https://idol-vod.48.cn/vod/live/$liveId/index.m3u8"

    private fun playlistPath(liveId: String) = "/vod/live/$liveId/index.m3u8"

    private fun segmentPath(liveId: String, name: String) = "/vod/live/$liveId/$name"

    private fun newCoordinator(timeoutMs: Long = 4_000L): ReplayDownloadCoordinator = ReplayDownloadCoordinator(
        journal = journal,
        files = files,
        remuxer = remuxer,
        assets = assets,
        client = deviceTestHlsClient(server, timeoutMs),
    )

    private fun coordinatorSource(source: ReplayMediaSource) {
        createdTasks += "replay-${source.liveId}"
    }

    private fun installHandler(
        liveId: String,
        fixture: FixtureSet,
        playlist: String = fixture.playlistText,
        playlistStatus: Int? = null,
        failFromIndex: Int? = null,
        delayFromIndex: Int? = null,
        delayMs: Long = 0L,
        dropAfterBytesFor: Set<Int> = emptySet(),
        segmentOverride: ((Int) -> ByteArray)? = null,
    ) {
        val prefix = segmentPath(liveId, "").removeSuffix("/") + "/"
        val byIndex = fixture.segmentNames.withIndex().associate { (index, name) -> index to name }
        server.handler = { request ->
            when {
                request.path == playlistPath(liveId) -> if (playlistStatus != null) {
                    DeviceHlsHttpServer.Response(status = playlistStatus)
                } else {
                    DeviceHlsHttpServer.Response(
                        body = playlist.toByteArray(),
                        contentType = "application/vnd.apple.mpegurl",
                    )
                }
                request.path.startsWith(prefix) && request.path.endsWith(".ts") -> {
                    val name = request.path.removePrefix(prefix)
                    val index = byIndex.entries.firstOrNull { it.value == name }?.key
                    if (index == null) {
                        DeviceHlsHttpServer.Response(status = 404)
                    } else if (failFromIndex != null && index >= failFromIndex) {
                        DeviceHlsHttpServer.Response(status = 403)
                    } else {
                        val body = segmentOverride?.invoke(index) ?: fixture.bytes(name)
                        DeviceHlsHttpServer.Response(
                            body = body,
                            contentType = "video/mp2t",
                            dropAfterBytes = if (index in dropAfterBytesFor) 256 else null,
                            delayMs = if (delayFromIndex != null && index >= delayFromIndex) delayMs else 0L,
                        )
                    }
                }
                else -> DeviceHlsHttpServer.Response(status = 404)
            }
        }
    }

    private suspend fun download(
        coordinator: ReplayDownloadCoordinator,
        source: ReplayMediaSource,
        redownload: Boolean = false,
    ): ReplayDownloadState {
        coordinatorSource(source)
        val starts = mutableListOf<String>()
        if (redownload) {
            coordinator.redownload(source) { starts += it }
        } else {
            coordinator.submit(source) { starts += it }
        }
        assertTrue("应启动下载任务", starts.isNotEmpty())
        return coordinator.execute(coordinator.taskId(source.liveId))
    }

    private fun segmentRequests() = server.requests.filter { it.path.endsWith(".ts") }

    private fun requestedIndexes(fixture: FixtureSet): Set<Int> =
        segmentRequests().mapNotNull { request ->
            val name = request.path.substringAfterLast('/')
            fixture.segmentNames.indexOf(name).takeIf { it >= 0 }
        }.toSet()

    private fun segmentFiles(taskId: String): List<String> =
        files.segmentsDirectory(taskId).listFiles { file -> file.isFile && file.name.endsWith(".ts") }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()

    /**
     * 以真实 HTTP 下载前 [keepCount] 个真实分片并写入权威 manifest，模拟在约 [keepCount]/10 处中断：
     * 只下载部分分片后停止，不执行拼接/转封装；随后由全新协调器从真实 journal/分片恢复。
     */
    private suspend fun seedRealPartialDownload(
        liveId: String,
        fixture: FixtureSet,
        coordinator: ReplayDownloadCoordinator,
        keepCount: Int,
        playlistText: String = fixture.playlistText,
    ) {
        val taskId = coordinator.taskId(liveId)
        coordinatorSource(source(liveId))
        journal.write(
            ReplayDownloadJournal.Record(
                id = taskId,
                liveId = liveId,
                playlistUrl = playlistUrl(liveId),
                title = "真实 HLS $liveId",
                streamerName = "测试主播",
                startedAtMs = 0L,
                segmentCount = fixture.segmentCount,
                status = ReplayDownloadJournal.ACTIVE,
            ),
        )
        val partialPlaylistText = buildString {
            val lines = playlistText.lines()
            var seenSegments = 0
            for (line in lines) {
                val trimmed = line.trim()
                when {
                    trimmed.isEmpty() -> Unit
                    trimmed.startsWith("#EXT-X-ENDLIST") -> Unit
                    trimmed.startsWith("#") -> appendLine(trimmed)
                    else -> if (seenSegments < keepCount) {
                        appendLine(trimmed)
                        seenSegments++
                    }
                }
            }
            appendLine("#EXT-X-ENDLIST")
        }
        val partialPlaylist = HlsMediaPlaylist.parse(partialPlaylistText, playlistUrl(liveId))
        assertEquals(keepCount, partialPlaylist.segments.size)
        val directory = files.segmentsDirectory(taskId).apply { mkdirs() }
        ReplaySegmentDownloader(deviceTestHlsClient(server, 4_000L), directory).download(
            playlist = partialPlaylist,
            tracker = SegmentProgressTracker(partialPlaylist.totalDurationMs),
            onSegmentReady = { segment, file ->
                coordinator.recordSegmentProof(taskId, fixture.segmentCount, segment, file)
            },
            reusableExisting = { _, _ -> false },
        )
        assertEquals((0 until keepCount).map { "$it.ts" }, segmentFiles(taskId))
        assertEquals(keepCount, ReplaySegmentManifest.decode(journal.read()?.segmentManifest).size)
        assertEquals(ReplayDownloadJournal.ACTIVE, journal.read()?.status)
    }

    private suspend fun savedOutput(saved: ReplayDownloadState.Saved): Pair<VideoAsset, File> {
        createdAssets += saved.assetId
        val asset = requireNotNull(assets.verify(saved.assetId)) { "素材必须已登记" }
        val access = asset.access as? VideoAssetAccess.File
        assertNotNull("真实素材应为私有副本访问", access)
        val file = File(access!!.path)
        assertTrue("登记文件必须存在：${file.absolutePath}", file.isFile)
        return asset to file
    }

    private fun copyEvidence(name: String, file: File) {
        val target = File(outputDir, name)
        file.copyTo(target, overwrite = true)
        println("REAL_HLS_OUTPUT name=$name path=${target.absolutePath} bytes=${target.length()}")
    }

    private fun verifyRealMedia(asset: VideoAsset, file: File, fixture: FixtureSet, label: String) {
        val probe = Mp4Probe().describe(file)
        assertEquals("$label 视频编码应为 H.264", "video/avc", probe.videoMime)
        assertEquals("$label 音频编码应为 AAC", "audio/mp4a-latm", probe.audioMime)
        assertTrue("$label 应包含视频与音频轨", probe.trackCount >= 2)
        assertTrue(
            "$label 输出时长应接近 ${fixture.expectedDurationUs}us，实际 ${probe.durationUs}",
            abs(probe.durationUs - fixture.expectedDurationUs) <= 1_500_000L,
        )
        assertEquals(fixture.width, asset.metadata.displayWidth)
        assertEquals(fixture.height, asset.metadata.displayHeight)
        assertTrue("$label 应识别到音频轨", asset.metadata.hasAudio)
        assertEquals("video/avc", asset.metadata.videoMime)
        assertEquals("audio/mp4a-latm", asset.metadata.audioMime)
        val fps = asset.metadata.frameRate
        assertTrue("$label 帧率应接近 30fps，实际 $fps", fps != null && abs(fps - 30f) <= 1f)
        assertTrue(
            "$label 素材时长应接近 ${fixture.expectedDurationUs}us，实际 ${asset.metadata.durationUs}",
            abs(asset.metadata.durationUs - fixture.expectedDurationUs) <= 1_500_000L,
        )
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt()
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong()
            assertEquals(fixture.width, width)
            assertEquals(fixture.height, height)
            assertTrue(
                "$label MediaMetadataRetriever 时长异常：$durationMs",
                durationMs != null && abs(durationMs * 1_000L - fixture.expectedDurationUs) <= 1_500_000L,
            )
            assertNotNull(
                "$label 应可提取视频帧时间：${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)}",
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO),
            )
        } finally {
            retriever.release()
        }
        copyEvidence("${label}.mp4", file)
    }

    @Test
    fun h01_fullRealHlsDownloadRemuxAdoptAndVerify() = runBlocking {
        val liveId = "d304-real-h01"
        val fixture = fixture("a_720p30_30s")
        installHandler(liveId, fixture)
        val coordinator = newCoordinator()
        val source = source(liveId)
        val state = download(coordinator, source)
        assertTrue("真实 HLS 下载转封装应成功：$state", state is ReplayDownloadState.Saved)
        val saved = state as ReplayDownloadState.Saved
        val (asset, output) = savedOutput(saved)
        verifyRealMedia(asset, output, fixture, "h01_720p30_30s")

        assertEquals("replay:$liveId", asset.sourceId)
        assertEquals(1, asset.version)
        assertEquals(ReplayDownloadJournal.SAVED, journal.read()?.status)
        assertFalse("成功后应清理任务工作目录", files.workDirectory(coordinator.taskId(liveId)).exists())

        val requests = server.requests
        assertEquals("播放列表应请求 1 次", 1, server.count(playlistPath(liveId)))
        fixture.segmentNames.forEach { name ->
            assertEquals("分片 $name 应只请求 1 次", 1, server.count(segmentPath(liveId, name)))
        }
        val expectedBytes = fixture.totalSegmentBytes + fixture.playlistText.toByteArray().size
        assertEquals("首次完整下载传输字节应精确匹配", expectedBytes, server.bytesServed)
        println(
            "REAL_HLS_STATS h01 segments=${fixture.segmentCount} completed=${fixture.segmentCount} " +
                "reused=0 redownloaded=${fixture.segmentCount} httpRequests=${requests.size} " +
                "bytes=${server.bytesServed} outputBytes=${output.length()}",
        )
    }

    @Test
    fun h02_interruptAroundThirtyPercentThenResumeRealHls() = runBlocking {
        val liveId = "d304-real-h02"
        val fixture = fixture("a_720p30_30s")
        val keep = 3 // 10 段中先真实下载 3 段 = 30%
        installHandler(liveId, fixture)
        val seeded = newCoordinator()
        seedRealPartialDownload(liveId, fixture, seeded, keep)
        val phase1Requests = server.requests.size
        val phase1Bytes = server.bytesServed
        assertEquals("首次下载应只请求前 3 个真实分片", keep, segmentRequests().size)
        assertEquals(
            (0 until keep).sumOf { File(fixture.dir, fixture.segmentNames[it]).length() },
            phase1Bytes,
        )

        server.resetCounters()
        installHandler(liveId, fixture)
        // 全新协调器模拟进程重建后的恢复：Interrupted(resumable) → 只重下剩余分片。
        val coordinator = newCoordinator()
        coordinator.restore()
        val restored = coordinator.state.value
        assertTrue("中断后应恢复为 Interrupted：$restored", restored is ReplayDownloadState.Interrupted)
        assertTrue((restored as ReplayDownloadState.Interrupted).resumable)
        val source = source(liveId)
        val second = download(coordinator, source)
        assertTrue("恢复后应完成真实下载与转封装：$second", second is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(second as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h02_resumed_after_30pct")

        val requested = requestedIndexes(fixture)
        assertEquals("恢复后只应请求剩余分片", (keep until fixture.segmentCount).toSet(), requested)
        assertEquals("恢复后每个剩余分片只请求 1 次", fixture.segmentCount - keep, segmentRequests().size)
        (0 until keep).forEach { index ->
            assertEquals("已确认分片 $index 不得重新请求", 0, server.count(segmentPath(liveId, fixture.segmentNames[index])))
        }
        val expectedResumeBytes = (keep until fixture.segmentCount).sumOf {
            File(fixture.dir, fixture.segmentNames[it]).length()
        } + fixture.playlistText.toByteArray().size
        assertEquals(expectedResumeBytes, server.bytesServed)
        println(
            "REAL_HLS_STATS h02 firstCompleted=$keep reused=$keep " +
                "redownloaded=${fixture.segmentCount - keep} httpRequestsPhase1=$phase1Requests " +
                "bytesPhase1=$phase1Bytes httpRequestsPhase2=${server.requests.size} bytesPhase2=${server.bytesServed}",
        )
    }

    @Test
    fun h03_interruptAroundSeventyPercentThenResumeRealHls() = runBlocking {
        val liveId = "d304-real-h03"
        val fixture = fixture("a_720p30_30s")
        val keep = 7 // 10 段中先真实下载 7 段 = 70%
        installHandler(liveId, fixture)
        val seeded = newCoordinator()
        seedRealPartialDownload(liveId, fixture, seeded, keep)
        val phase1Requests = server.requests.size
        val phase1Bytes = server.bytesServed
        assertEquals(keep, segmentRequests().size)

        server.resetCounters()
        installHandler(liveId, fixture)
        val coordinator = newCoordinator()
        coordinator.restore()
        val restored = coordinator.state.value
        assertTrue("中断后应恢复为 Interrupted：$restored", restored is ReplayDownloadState.Interrupted)
        assertTrue((restored as ReplayDownloadState.Interrupted).resumable)
        val second = download(coordinator, source(liveId))
        assertTrue("恢复后应完成：$second", second is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(second as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h03_resumed_after_70pct")

        assertEquals((keep until fixture.segmentCount).toSet(), requestedIndexes(fixture))
        assertEquals(fixture.segmentCount - keep, segmentRequests().size)
        (0 until keep).forEach { index ->
            assertEquals("已确认分片 $index 不得重新请求", 0, server.count(segmentPath(liveId, fixture.segmentNames[index])))
        }
        println(
            "REAL_HLS_STATS h03 firstCompleted=$keep reused=$keep " +
                "redownloaded=${fixture.segmentCount - keep} httpRequestsPhase1=$phase1Requests " +
                "bytesPhase1=$phase1Bytes httpRequestsPhase2=${server.requests.size} bytesPhase2=${server.bytesServed}",
        )
    }

    @Test
    fun h04_corruptSingleSegmentRedownloadsOnlyInvalidSegment() = runBlocking {
        val liveId = "d304-real-h04"
        val fixture = fixture("a_720p30_30s")
        installHandler(liveId, fixture)
        val seeded = newCoordinator()
        seedRealPartialDownload(liveId, fixture, seeded, 5)
        val taskId = seeded.taskId(liveId)

        // 破坏已完成分片 2 的真实媒体字节，其余 4 个分片仍然有效。
        val corrupt = File(files.segmentsDirectory(taskId), "2.ts")
        corrupt.writeBytes(ByteArray(1024) { 0x11 })

        server.resetCounters()
        installHandler(liveId, fixture)
        val coordinator = newCoordinator()
        coordinator.restore()
        assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
        val source = source(liveId)
        // 损坏分片使严格续传门禁拒绝普通提交；显式重新下载按片校验并只重下无效片。
        val strict = runCatching { download(coordinator, source) }.exceptionOrNull()
        assertTrue("损坏分片应要求显式重新下载：$strict", strict != null)
        server.resetCounters()
        val second = download(coordinator, source, redownload = true)
        assertTrue("损坏分片重下后应成功：$second", second is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(second as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h04_corrupt_single_segment")

        val requested = requestedIndexes(fixture)
        assertEquals(
            "只应重下损坏分片 2 与原本未完成分片",
            setOf(2, 5, 6, 7, 8, 9),
            requested,
        )
        val reused = listOf(0, 1, 3, 4)
        reused.forEach { index ->
            assertEquals("有效分片 $index 不得重新请求", 0, server.count(segmentPath(liveId, fixture.segmentNames[index])))
        }
        println(
            "REAL_HLS_STATS h04 reused=${reused.size} redownloaded=${requested.size} " +
                "httpRequestsPhase2=${segmentRequests().size} bytesPhase2=${server.bytesServed}",
        )
    }

    @Test
    fun h05_deletedSingleSegmentRestoredByReuseOthers() = runBlocking {
        val liveId = "d304-real-h05"
        val fixture = fixture("a_720p30_30s")
        installHandler(liveId, fixture)
        val seeded = newCoordinator()
        seedRealPartialDownload(liveId, fixture, seeded, 5)
        val taskId = seeded.taskId(liveId)

        val deleted = File(files.segmentsDirectory(taskId), "4.ts")
        assertTrue(deleted.delete())

        server.resetCounters()
        installHandler(liveId, fixture)
        val coordinator = newCoordinator()
        coordinator.restore()
        assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
        val second = download(coordinator, source(liveId), redownload = true)
        assertTrue(second is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(second as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h05_deleted_single_segment")

        assertEquals(setOf(4, 5, 6, 7, 8, 9), requestedIndexes(fixture))
        println(
            "REAL_HLS_STATS h05 reused=4 redownloaded=${requestedIndexes(fixture).size} " +
                "httpRequestsPhase2=${segmentRequests().size} bytesPhase2=${server.bytesServed}",
        )
    }

    @Test
    fun h06_playlist403ThenReparseAndRedownloadRealHls() = runBlocking {
        val liveId = "d304-real-h06"
        val fixture = fixture("a_720p30_30s")
        installHandler(liveId, fixture, playlistStatus = 403)
        val coordinator = newCoordinator()
        val source = source(liveId)
        val first = download(coordinator, source)
        assertTrue(first is ReplayDownloadState.Failed)
        val failed = first as ReplayDownloadState.Failed
        assertTrue("失败消息应明确 HTTP 403：${failed.message}", failed.message.contains("403"))
        assertTrue("播放列表 403 时不得请求任何分片", segmentRequests().isEmpty())
        assertEquals(ReplayDownloadJournal.FAILED, journal.read()?.status)

        server.resetCounters()
        installHandler(liveId, fixture)
        val second = download(coordinator, source, redownload = true)
        assertTrue("重新解析播放列表后应成功：$second", second is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(second as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h06_playlist_403_reparse")
        assertEquals("重新解析应再次请求播放列表", 1, server.count(playlistPath(liveId)))
        assertEquals(fixture.segmentCount, segmentRequests().size)
        println(
            "REAL_HLS_STATS h06 playlistRequests=${server.requests.count { it.path == playlistPath(liveId) }} " +
                "segments=${segmentRequests().size} bytes=${server.bytesServed}",
        )
    }

    @Test
    fun h07_expiredSegmentUrlsRequireReparseAndRedownload() = runBlocking {
        val liveId = "d304-real-h07"
        val fixture = fixture("a_720p30_30s")
        val tokenV1 = fixture.playlistWithQuery { "token=v1" }
        installHandler(liveId, fixture, playlist = tokenV1)
        val seeded = newCoordinator()
        seedRealPartialDownload(liveId, fixture, seeded, 4, playlistText = tokenV1)
        assertEquals(4, segmentRequests().size)

        server.resetCounters()
        val tokenV2 = fixture.playlistWithQuery { "token=v2" }
        installHandler(liveId, fixture, playlist = tokenV2)
        val coordinator = newCoordinator()
        coordinator.restore()
        assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
        val second = download(coordinator, source(liveId), redownload = true)
        assertTrue("新签名播放列表应完成下载：$second", second is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(second as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h07_expired_url_reparse")

        val requests = segmentRequests()
        assertEquals("来源身份变化后全部分片按新地址重下", fixture.segmentCount, requests.size)
        assertTrue("所有分片必须使用新 token", requests.all { it.query.contains("token=v2") })
        println(
            "REAL_HLS_STATS h07 reused=0 redownloaded=${requests.size} " +
                "httpRequestsPhase2=${server.requests.size} bytesPhase2=${server.bytesServed}",
        )
    }

    @Test
    fun h08_singleSegmentQueryChangeRedownloadsOnlyThatSegment() = runBlocking {
        val liveId = "d304-real-h08"
        val fixture = fixture("a_720p30_30s")
        val tokenV1 = fixture.playlistWithQuery { "token=v1" }
        installHandler(liveId, fixture, playlist = tokenV1)
        val seeded = newCoordinator()
        seedRealPartialDownload(liveId, fixture, seeded, 5, playlistText = tokenV1)
        assertEquals(5, segmentRequests().size)

        server.resetCounters()
        val mixed = fixture.playlistWithQuery { index -> if (index == 2) "token=v2" else "token=v1" }
        installHandler(liveId, fixture, playlist = mixed)
        val coordinator = newCoordinator()
        coordinator.restore()
        assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
        val second = download(coordinator, source(liveId), redownload = true)
        assertTrue(second is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(second as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h08_query_change_single")

        val requests = segmentRequests()
        assertEquals(setOf(2, 5, 6, 7, 8, 9), requestedIndexes(fixture))
        val changed = requests.first { it.path.endsWith("/${fixture.segmentNames[2]}") }
        assertTrue("变更参数的分片应使用新 token：${changed.query}", changed.query.contains("token=v2"))
        val unchanged = requests.first { it.path.endsWith("/${fixture.segmentNames[5]}") }
        assertTrue("未变化分片保留原 token：${unchanged.query}", unchanged.query.contains("token=v1"))
        listOf(0, 1, 3, 4).forEach { index ->
            assertEquals(
                "未变化分片 $index 不得重下",
                0,
                server.count(segmentPath(liveId, fixture.segmentNames[index])),
            )
        }
        println(
            "REAL_HLS_STATS h08 reused=4 redownloaded=${requests.size} " +
                "httpRequestsPhase2=${server.requests.size} bytesPhase2=${server.bytesServed}",
        )
    }

    /**
     * H09 契约边界：分片复用基于权威 manifest 的「URL 来源身份 + mediaSequence + 本地长度/SHA-256」。
     * 当远端在同一 URL 下替换了媒体字节（且长度相同、无 ETag/版本证明）时，本地无法检测；
     * 可检测的远端变化是 URL/查询参数、mediaSequence、分片数量变化（见 H07/H08/A17/A18）。
     * 本用例断言当前契约：同 URL 同索引内容变化不会被误认为需要重下（现有字节被复用），
     * 新下载的剩余分片来自新内容；不得在文档中声称可识别所有远端内容变更。
     */
    @Test
    fun h09_sameIndexRemoteContentChangeWithIdenticalUrlIsNotDetectableWithoutAuthoritativeProof() = runBlocking {
        val liveId = "d304-real-h09"
        val fixtureA = fixture("a_720p30_30s")
        val fixtureC = fixture("c_720p30_30s_variant")
        assertEquals(fixtureA.segmentCount, fixtureC.segmentCount)
        installHandler(liveId, fixtureA)
        val seeded = newCoordinator()
        seedRealPartialDownload(liveId, fixtureA, seeded, 6)
        assertEquals(6, segmentRequests().size)

        // 远端在同一 URL 下改为 variant 内容（没有 ETag/版本头可证明内容变更）。
        server.resetCounters()
        installHandler(liveId, fixtureA, segmentOverride = { index -> fixtureC.bytes(fixtureC.segmentNames[index]) })
        val coordinator = newCoordinator()
        coordinator.restore()
        assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
        val second = download(coordinator, source(liveId))
        assertTrue("相同来源身份下按既有契约应完成：$second", second is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(second as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixtureA, "h09_same_url_content_change")

        assertEquals(
            "同 URL 内容变化缺少权威证明时：已完成分片被复用，仅下载剩余分片",
            setOf(6, 7, 8, 9),
            requestedIndexes(fixtureA),
        )
        listOf(0, 1, 2, 3, 4, 5).forEach { index ->
            assertEquals(
                "同 URL 同索引分片 $index 不会被重下",
                0,
                server.count(segmentPath(liveId, fixtureA.segmentNames[index])),
            )
        }
        println(
            "REAL_HLS_STATS h09 reused=6 redownloaded=4 sameUrlContentChangeDetectable=false " +
                "requiresAuthoritativeProof=ETag-or-version",
        )
    }

    @Test
    fun h11_cancelThenResubmitReusesConfirmedSegments() = runBlocking {
        val liveId = "d304-real-h11"
        val fixture = fixture("a_720p30_30s")
        installHandler(liveId, fixture, delayFromIndex = 3, delayMs = 700L)
        val coordinator = newCoordinator()
        val source = source(liveId)
        coordinatorSource(source)
        val taskId = coordinator.taskId(liveId)
        coordinator.submit(source) {}
        val job = launch(Dispatchers.IO) { runCatching { coordinator.execute(taskId) } }
        val deadline = System.currentTimeMillis() + 30_000L
        while (System.currentTimeMillis() < deadline && segmentFiles(taskId).size < 3) {
            delay(100)
        }
        val beforeCancel = segmentFiles(taskId)
        assertTrue("取消前应至少完成 3 个分片：$beforeCancel", beforeCancel.size >= 3)
        job.cancel()
        job.join()
        assertTrue("取消后应为 Cancelled：${coordinator.state.value}", coordinator.state.value is ReplayDownloadState.Cancelled)
        assertEquals(ReplayDownloadJournal.CANCELLED, journal.read()?.status)
        assertTrue("取消后保留已确认分片", segmentFiles(taskId).containsAll(beforeCancel))
        assertFalse("取消后不得留下拼接产物", files.joinedFile(taskId).exists())
        assertFalse("取消后不得留下封装产物", files.outputFile(taskId).exists())
        // 以取消落定后 journal 中的权威分片证明为准：文件已原子改名但证明尚未写入的极窄窗口
        // 在设备性能差异下可能出现在取消临界点，由恢复流程安全地重新获取，不应误判为已确认分片。
        val confirmedAfterCancel = ReplaySegmentManifest.decode(journal.read()?.segmentManifest).keys.toSet()
        assertTrue("取消后应至少保留 3 个已确认分片证明：$confirmedAfterCancel", confirmedAfterCancel.size >= 3)

        server.resetCounters()
        installHandler(liveId, fixture)
        val resumed = download(coordinator, source)
        assertTrue("取消后重新提交应完成：$resumed", resumed is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(resumed as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h11_cancel_resubmit")
        val requested = requestedIndexes(fixture)
        confirmedAfterCancel.forEach { index ->
            assertTrue("已确认分片 $index 不应再次请求", index !in requested)
        }
        val reused = confirmedAfterCancel.size
        assertEquals(fixture.segmentCount - reused, segmentRequests().size)
        assertEquals((0 until fixture.segmentCount).toSet() - confirmedAfterCancel, requested)
        println(
            "REAL_HLS_STATS h11 cancelledCompleted=$reused reused=$reused " +
                "redownloaded=${fixture.segmentCount - reused} httpRequestsPhase2=${server.requests.size} " +
                "bytesPhase2=${server.bytesServed}",
        )
    }

    @Test
    fun h12_completedResubmitReusesAssetWithoutDuplicateDownloadOrAdopt() = runBlocking {
        val liveId = "d304-real-h12"
        val fixture = fixture("a_720p30_30s")
        installHandler(liveId, fixture)
        val coordinator = newCoordinator()
        val source = source(liveId)
        val saved = download(coordinator, source)
        assertTrue(saved is ReplayDownloadState.Saved)
        val first = saved as ReplayDownloadState.Saved
        val (asset, output) = savedOutput(first)
        val bytesBefore = output.readBytes()

        server.resetCounters()
        val starts = mutableListOf<String>()
        coordinator.submit(source) { starts += it }
        assertTrue("已完成任务重复提交不得再启动下载服务", starts.isEmpty())
        assertEquals(saved, coordinator.state.value)
        assertEquals("完成后不得重复下载", 0, server.requests.size)
        assertEquals(ReplayDownloadJournal.SAVED, journal.read()?.status)
        val reused = assets.findReusableBySourceId("replay:$liveId")
        assertEquals("应复用同一素材", first.assetId, reused?.id)
        assertEquals("不得重复登记新版本", 1, assets.verify(first.assetId)?.version)
        assertTrue("素材文件内容不得被改写", bytesBefore.contentEquals(output.readBytes()))
        assertEquals("replay:$liveId", asset.sourceId)
        println(
            "REAL_HLS_STATS h12 duplicateStarts=0 httpRequests=0 assetReused=true " +
                "assetVersion=${assets.verify(first.assetId)?.version}",
        )
    }

    @Test
    fun h13_editorPreviewPlayerLoadsDownloadedRealMedia() = runBlocking {
        val liveId = "d304-real-h13"
        val fixture = fixture("a_720p30_30s")
        installHandler(liveId, fixture)
        val coordinator = newCoordinator()
        val saved = download(coordinator, source(liveId))
        assertTrue(saved is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(saved as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h13_editor_preview")

        val player = ExoVideoPlayer(context)
        try {
            runOnMain { player.load(asset) }
            awaitCondition("播放器未进入 Ready：${player.status.value}", 15_000L) {
                player.status.value.state == VideoPlayerStatus.PlaybackState.Ready
            }
            assertTrue("编辑器预览应识别视频轨", player.status.value.hasVideo)
            assertTrue(
                "预览时长应接近真实素材：${player.status.value.durationUs}",
                abs(player.status.value.durationUs - fixture.expectedDurationUs) <= 1_500_000L,
            )
            runOnMain { player.seekTo(5_000_000L) }
            awaitCondition("预览 seek 定位未到 5s：${runOnMainResult { player.currentPositionUs() }}", 10_000L) {
                abs(runOnMainResult { player.currentPositionUs() } - 5_000_000L) <= 500_000L
            }
            println(
                "REAL_HLS_STATS h13 previewReady=true durationUs=${player.status.value.durationUs} " +
                    "seekPositionUs=${runOnMainResult { player.currentPositionUs() }}",
            )
        } finally {
            runOnMain { player.release() }
        }
    }

    @Test
    fun h14_exportActualVideoUsingDownloadedAsset() = runBlocking {
        val liveId = "d304-real-h14"
        val fixture = fixture("a_720p30_30s")
        installHandler(liveId, fixture)
        val coordinator = newCoordinator()
        val saved = download(coordinator, source(liveId))
        assertTrue(saved is ReplayDownloadState.Saved)
        val (asset, output) = savedOutput(saved as ReplayDownloadState.Saved)
        verifyRealMedia(asset, output, fixture, "h14_downloaded_asset_only")

        val entry = EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
        val repository = entry.exportRepository()
        val switch = entry.engineSwitch()
        val exportJournal = ExportJournal(context)
        val journalFile = File(context.noBackupFilesDir, "last_export.json")
        val journalBackup = if (journalFile.exists()) journalFile.readBytes() else null
        val previousEngine = switch.read()
        runCatching {
            instrumentation.uiAutomation
                .grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
        var publishedUri: String? = null
        try {
            runBlocking { switch.write(com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind.Media3) }
            val timeline = List(3) { index ->
                Comment(index * 1_000L + 200L, "观众 $index", "真实回放导出 Clip $index")
            }
            val style = VideoStyle(
                size = VideoSize.MEDIUM,
                background = 0xff00ff00.toInt(),
                text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
                durationMs = 5_000,
            )
            val plan = ExportPlan(
                timeline = timeline,
                style = style,
                clip = ExportClip(0L, 5_000_000L, true, VideoStyle.FPS),
                video = asset,
                mode = ExportMode.Composition,
            )
            repository.submit(plan)
            val deadline = System.currentTimeMillis() + 180_000L
            var terminal: ExportState = repository.state.value
            while (System.currentTimeMillis() < deadline) {
                terminal = repository.state.value
                if (terminal is ExportState.Saved || terminal is ExportState.Failed ||
                    terminal is ExportState.Cancelled || terminal is ExportState.Interrupted
                ) {
                    break
                }
                Thread.sleep(300)
            }
            assertTrue("使用下载素材的真实合成导出应成功：$terminal", terminal is ExportState.Saved)
            val exportSaved = terminal as ExportState.Saved
            publishedUri = exportSaved.uri
            val exported = File(outputDir, "h14_export_composition.mp4")
            context.contentResolver.openInputStream(Uri.parse(exportSaved.uri))!!.use { input ->
                exported.outputStream().use { outputStream -> input.copyTo(outputStream) }
            }
            assertTrue("导出文件应可读取", exported.length() > 100_000L)
            val probe = Mp4Probe().describe(exported)
            assertEquals("video/avc", probe.videoMime)
            assertEquals("audio/mp4a-latm", probe.audioMime)
            assertTrue("导出时长应约 5s：${probe.durationUs}", abs(probe.durationUs - 5_000_000L) <= 1_000_000L)
            println(
                "REAL_HLS_OUTPUT name=h14_export_composition.mp4 path=${exported.absolutePath} bytes=${exported.length()}",
            )
            println(
                "REAL_HLS_STATS h14 exportSaved=true uri=${exportSaved.uri} outputBytes=${exported.length()} " +
                    "durationUs=${probe.durationUs}",
            )
        } finally {
            publishedUri?.let { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            val backup = journalBackup
            if (backup != null) journalFile.writeBytes(backup) else runCatching { journalFile.delete() }
            runCatching { switch.write(previousEngine) }
            runCatching { exportJournal.clear() }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        instrumentation.runOnMainSync(block)
    }

    private fun <T> runOnMainResult(block: () -> T): T {
        var result: Any? = null
        instrumentation.runOnMainSync { result = block() }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun awaitCondition(message: String, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        throw AssertionError(message)
    }
}
