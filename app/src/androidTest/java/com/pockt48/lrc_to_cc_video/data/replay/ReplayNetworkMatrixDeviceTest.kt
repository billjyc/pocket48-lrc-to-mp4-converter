package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.data.replay.hls.HlsMediaPlaylist
import com.pockt48.lrc_to_cc_video.data.replay.hls.ReplaySegmentDownloader
import com.pockt48.lrc_to_cc_video.data.replay.hls.SegmentProgressTracker
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.RemuxResult
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.ReplayPlaylist
import com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayRemuxer
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * D3-04 专项 A 真机网络矩阵：真实设备本地 HTTP 服务 + 真实 journal/分片目录 + 真实协调器状态机。
 * 覆盖正常下载、断流保留有效分片、进程重启恢复、有效分片复用、缺失/损坏/截断重下、
 * 旧版缺来源身份清单、播放列表刷新/签名过期、播放列表 403、分片 403、存储不足、取消与任务替换。
 */
@RunWith(AndroidJUnit4::class)
class ReplayNetworkMatrixDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val journal = ReplayDownloadJournal(context)
    private val files = ReplayDownloadFiles(context)
    private val createdTasks = mutableListOf<String>()

    @After
    fun cleanUp() {
        createdTasks.forEach { runCatching { files.deleteTask(it) } }
        createdTasks.clear()
        runCatching { journal.clear() }
    }

    private fun tsPackets(packets: Int, seed: Int): ByteArray =
        ByteArray(188 * packets).also { bytes ->
            var offset = 0
            while (offset < bytes.size) {
                bytes[offset] = 0x47
                bytes[offset + 1] = (seed and 0xFF).toByte()
                offset += 188
            }
        }

    private fun playlistText(
        liveId: String,
        count: Int,
        mediaSequence: Long = 0L,
        token: String = "v1",
    ): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-TARGETDURATION:2")
        appendLine("#EXT-X-MEDIA-SEQUENCE:$mediaSequence")
        repeat(count) { index ->
            appendLine("#EXTINF:1.0,")
            appendLine("${index.toString().padStart(3, '0')}.ts?token=$token")
        }
        appendLine("#EXT-X-ENDLIST")
    }

    private fun liveId(tag: String): String = "d304-$tag-${UUID.randomUUID()}"

    private fun playlistUrl(liveId: String, query: String = ""): String =
        "https://idol-vod.48.cn/vod/live/$liveId/index.m3u8$query"

    private fun playlistPath(liveId: String): String = "/vod/live/$liveId/index.m3u8"

    private fun segmentPath(liveId: String, index: Int): String =
        "/vod/live/$liveId/${index.toString().padStart(3, '0')}.ts"

    private fun source(liveId: String, playlistUrl: String = playlistUrl(liveId)) = ReplayMediaSource(
        liveId = liveId,
        playlistUrl = playlistUrl,
        title = "网络矩阵",
        streamerName = "主播",
        startedAtMs = 0L,
    )

    private fun coordinator(
        server: DeviceHlsHttpServer,
        downloadFiles: ReplayDownloadFiles = files,
        client: okhttp3.OkHttpClient = deviceTestHlsClient(server),
    ) = ReplayDownloadCoordinator(
        journal = journal,
        files = downloadFiles,
        remuxer = PassThroughRemuxer(),
        assets = RecordingVideoAssets(),
        client = client,
    )

    private fun parsePlaylist(text: String, liveId: String): ReplayPlaylist =
        HlsMediaPlaylist.parse(text, playlistUrl(liveId))

    private fun okHandler(
        liveId: String,
        payloads: List<ByteArray>,
        playlist: String,
    ): (DeviceHlsHttpServer.Request) -> DeviceHlsHttpServer.Response = { request ->
        when {
            request.path == playlistPath(liveId) ->
                DeviceHlsHttpServer.Response(body = playlist.toByteArray(), contentType = "application/vnd.apple.mpegurl")
            request.path.endsWith(".ts") -> {
                val index = request.path.substringAfterLast('/').substringBefore('.').toIntOrNull()
                if (index != null && index in payloads.indices) {
                    DeviceHlsHttpServer.Response(body = payloads[index], contentType = "video/mp2t")
                } else {
                    DeviceHlsHttpServer.Response(status = 404)
                }
            }
            else -> DeviceHlsHttpServer.Response(status = 404)
        }
    }

    private fun record(
        taskId: String,
        liveId: String,
        playlistUrl: String,
        segmentCount: Int,
        manifest: String,
        status: String = ReplayDownloadJournal.ACTIVE,
    ) = ReplayDownloadJournal.Record(
        id = taskId,
        liveId = liveId,
        playlistUrl = playlistUrl,
        title = "网络矩阵",
        streamerName = "主播",
        startedAtMs = 0L,
        downloadedBytes = 0L,
        segmentCount = segmentCount,
        completedSegments = 0,
        status = status,
        segmentManifest = manifest,
    )

    private fun segmentRequests(server: DeviceHlsHttpServer): List<DeviceHlsHttpServer.Request> =
        server.requests.filter { it.path.endsWith(".ts") }

    private fun downloadSegments(
        server: DeviceHlsHttpServer,
        taskId: String,
        playlist: ReplayPlaylist,
        proofs: MutableMap<Int, ReplaySegmentProof>,
    ) {
        val directory = files.segmentsDirectory(taskId).apply { mkdirs() }
        runBlocking {
            ReplaySegmentDownloader(deviceTestHlsClient(server), directory).download(
                playlist = playlist,
                tracker = SegmentProgressTracker(playlist.totalDurationMs),
                onSegmentReady = { segment, target ->
                    proofs[segment.index] = requireNotNull(ReplaySegmentManifest.proofFor(target, segment))
                },
                reusableExisting = { _, _ -> false },
            )
        }
    }

    private fun legacyManifest(proofs: Map<Int, ReplaySegmentProof>): String =
        proofs.values.joinToString(",", "[", "]") { proof ->
            """{"index":${proof.index},"bytes":${proof.bytes},"sha256":"${proof.sha256}"}"""
        }

    @Test
    fun normalDownloadCompletesWithRealHttpAndRemovesTaskDirectory() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("normal")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            val payloads = (0..2).map { tsPackets(2, it + 1) }
            server.handler = okHandler(id, payloads, playlistText(id, 3))
            val coordinator = coordinator(server)
            coordinator.submit(source(id)) {}
            val result = coordinator.execute(taskId)
            assertTrue("真实 HTTP 下载应成功：$result", result is ReplayDownloadState.Saved)
            assertEquals(1, server.count(playlistPath(id)))
            (0..2).forEach { index ->
                assertEquals(1, server.count(segmentPath(id, index)))
            }
            assertFalse("成功后应清理工作目录", files.segmentsDirectory(taskId).exists())
            assertEquals(ReplayDownloadJournal.SAVED, journal.read()?.status)
        } finally {
            server.close()
        }
    }

    @Test
    fun failedDownloadKeepsValidSegmentsAcrossRestartAndReusesThemOnRetry() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("restart")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            val payloads = (0..3).map { tsPackets(2, it + 7) }
            val playlist = playlistText(id, 4)
            server.handler = { request ->
                if (request.path == segmentPath(id, 2)) {
                    DeviceHlsHttpServer.Response(status = 503)
                } else {
                    okHandler(id, payloads, playlist)(request)
                }
            }
            val first = coordinator(server)
            first.submit(source(id)) {}
            val failed = first.execute(taskId)
            assertTrue("分片 503 应失败：$failed", failed is ReplayDownloadState.Failed)
            assertTrue((failed as ReplayDownloadState.Failed).message.contains("503"))
            listOf(0, 1, 3).forEach { index ->
                assertTrue("已下载分片必须保留：$index", File(files.segmentsDirectory(taskId), "$index.ts").isFile)
            }
            assertFalse(File(files.segmentsDirectory(taskId), "2.ts").exists())
            val manifest = ReplaySegmentManifest.decode(journal.read()?.segmentManifest)
            assertEquals(setOf(0, 1, 3), manifest.keys)

            // 进程重启：新协调器从 journal 恢复；失败任务保留分片，不误删可复用分片。
            val second = coordinator(server)
            second.restore()
            assertTrue(second.state.value is ReplayDownloadState.Failed)
            assertTrue(files.segmentsDirectory(taskId).isDirectory)

            server.resetCounters()
            server.handler = okHandler(id, payloads, playlist)
            second.submit(source(id)) {}
            val retried = second.execute(taskId)
            assertTrue("重试应完成：$retried", retried is ReplayDownloadState.Saved)
            assertEquals(
                "仅重新下载失败分片",
                setOf(segmentPath(id, 2)),
                segmentRequests(server).map { it.path }.toSet(),
            )
            assertEquals(1, segmentRequests(server).size)
        } finally {
            server.close()
        }
    }

    @Test
    fun interruptedTaskWithCorruptSegmentRequiresExplicitRedownloadAndReusesOthers() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("corrupt")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            val payloads = (0..2).map { tsPackets(2, it + 11) }
            val playlist = playlistText(id, 3)
            val parsed = parsePlaylist(playlist, id)
            server.handler = okHandler(id, payloads, playlist)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            downloadSegments(server, taskId, parsed, proofs)
            journal.write(record(taskId, id, playlistUrl(id), 3, ReplaySegmentManifest.encode(proofs)))

            val coordinator = coordinator(server)
            coordinator.restore()
            assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
            assertEquals(ReplayResumeStatus.Available, coordinator.checkResumable(taskId, id).status)

            // 分片 1 内容损坏：必须判定为不可续传，严格提交被拒绝且保留原分片。
            val corrupt = payloads[1].copyOf().also { it[188] = 0x00 }
            File(files.segmentsDirectory(taskId), "1.ts").writeBytes(corrupt)
            val check = coordinator.checkResumable(taskId, id)
            assertEquals(ReplayResumeStatus.NeedsReparse, check.status)
            assertEquals("invalid_segment", check.reason)

            val strict = runCatching { coordinator.submit(source(id)) {} }
            assertTrue("不可续传时普通提交必须拒绝", strict.exceptionOrNull() is ReplayDownloadException)
            assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
            assertTrue(File(files.segmentsDirectory(taskId), "0.ts").isFile)

            // 显式重新下载允许继续，只重下损坏分片，其余有效分片复用。
            server.resetCounters()
            coordinator.redownload(source(id)) {}
            val saved = coordinator.execute(taskId)
            assertTrue("显式重新下载应完成：$saved", saved is ReplayDownloadState.Saved)
            assertEquals(
                setOf(segmentPath(id, 1)),
                segmentRequests(server).map { it.path }.toSet(),
            )
            assertEquals(1, segmentRequests(server).size)
        } finally {
            server.close()
        }
    }

    @Test
    fun legacyManifestWithoutSourceIdentityRedownloadsAllViaExplicitPath() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("legacy")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            val payloads = (0..2).map { tsPackets(2, it + 13) }
            val playlist = playlistText(id, 3)
            val parsed = parsePlaylist(playlist, id)
            server.handler = okHandler(id, payloads, playlist)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            downloadSegments(server, taskId, parsed, proofs)
            // 旧版本清单缺少来源身份 / media sequence。
            journal.write(record(taskId, id, playlistUrl(id), 3, legacyManifest(proofs)))

            val coordinator = coordinator(server)
            coordinator.restore()
            val check = coordinator.checkResumable(taskId, id)
            assertEquals(ReplayResumeStatus.NeedsReparse, check.status)
            assertEquals("integrity_unconfirmed", check.reason)
            val strict = runCatching { coordinator.submit(source(id)) {} }
            assertTrue(strict.exceptionOrNull() is ReplayDownloadException)

            server.resetCounters()
            coordinator.redownload(source(id)) {}
            val saved = coordinator.execute(taskId)
            assertTrue(saved is ReplayDownloadState.Saved)
            assertEquals(
                setOf(0, 1, 2).map { segmentPath(id, it) }.toSet(),
                segmentRequests(server).map { it.path }.toSet(),
            )
            assertEquals(3, segmentRequests(server).size)
        } finally {
            server.close()
        }
    }

    @Test
    fun refreshedPlaylistWithNewTokensRedownloadsSegments() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("refresh")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            val payloads = (0..2).map { tsPackets(2, it + 17) }
            val oldPlaylist = playlistText(id, 3, token = "v1")
            val parsed = parsePlaylist(oldPlaylist, id)
            server.handler = okHandler(id, payloads, oldPlaylist)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            downloadSegments(server, taskId, parsed, proofs)
            journal.write(record(taskId, id, playlistUrl(id), 3, ReplaySegmentManifest.encode(proofs)))

            val coordinator = coordinator(server)
            coordinator.restore()
            assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)

            // 链接过期后重新解析得到新播放列表 URL 与新的分片签名参数。
            val freshPlaylist = playlistText(id, 3, token = "v2")
            server.resetCounters()
            server.handler = okHandler(id, payloads, freshPlaylist)
            coordinator.submit(source(id, playlistUrl(id, "?token=new"))) {}
            val saved = coordinator.execute(taskId)
            assertTrue("新播放列表应重新下载完成：$saved", saved is ReplayDownloadState.Saved)
            assertTrue(segmentRequests(server).isNotEmpty())
            assertEquals(3, segmentRequests(server).size)
            assertTrue(segmentRequests(server).all { it.query.contains("token=v2") })
            val playlistRequest = server.requests.single { it.path == playlistPath(id) }
            assertTrue("应使用重新解析后的播放列表地址", playlistRequest.query.contains("token=new"))
        } finally {
            server.close()
        }
    }

    @Test
    fun playlistHttp403FailsWithoutDownloadingAnySegment() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("playlist403")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            server.handler = { request ->
                if (request.path == playlistPath(id)) {
                    DeviceHlsHttpServer.Response(status = 403)
                } else {
                    DeviceHlsHttpServer.Response(body = tsPackets(1, 1))
                }
            }
            val coordinator = coordinator(server)
            coordinator.submit(source(id)) {}
            val failed = coordinator.execute(taskId)
            assertTrue(failed is ReplayDownloadState.Failed)
            assertTrue((failed as ReplayDownloadState.Failed).message.contains("HTTP 403"))
            assertTrue("播放列表失败不得请求分片", segmentRequests(server).isEmpty())
            assertTrue(coordinator.state.value is ReplayDownloadState.Failed)
        } finally {
            server.close()
        }
    }

    @Test
    fun segmentHttp403FailsTaskAndKeepsCompletedSegments() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("segment403")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            val payloads = (0..1).map { tsPackets(2, it + 19) }
            val playlist = playlistText(id, 2)
            server.handler = { request ->
                if (request.path == segmentPath(id, 1)) {
                    DeviceHlsHttpServer.Response(status = 403)
                } else {
                    okHandler(id, payloads, playlist)(request)
                }
            }
            val coordinator = coordinator(server)
            coordinator.submit(source(id)) {}
            val failed = coordinator.execute(taskId)
            assertTrue(failed is ReplayDownloadState.Failed)
            assertTrue((failed as ReplayDownloadState.Failed).message.contains("403"))
            assertTrue(File(files.segmentsDirectory(taskId), "0.ts").isFile)
            assertFalse(File(files.segmentsDirectory(taskId), "1.ts").exists())
        } finally {
            server.close()
        }
    }

    @Test
    fun insufficientStorageFailsBeforeAnyNetworkRequest() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("storage")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            server.handler = okHandler(id, listOf(tsPackets(1, 1)), playlistText(id, 1))
            val limitedFiles = ReplayDownloadFiles(context, availableSpaceBytes = 0L)
            val coordinator = coordinator(server, downloadFiles = limitedFiles)
            coordinator.submit(source(id)) {}
            val failed = coordinator.execute(taskId)
            assertTrue(failed is ReplayDownloadState.Failed)
            assertTrue((failed as ReplayDownloadState.Failed).message.contains("存储空间不足"))
            assertTrue("空间不足必须在网络请求前失败", server.requests.isEmpty())
        } finally {
            server.close()
        }
    }

    @Test
    fun interruptedActiveTaskWithMissingSegmentResumesAndRedownloadsOnlyMissing() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("missing")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            val payloads = (0..2).map { tsPackets(2, it + 23) }
            val playlist = playlistText(id, 3)
            val parsed = parsePlaylist(playlist, id)
            server.handler = okHandler(id, payloads, playlist)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            downloadSegments(server, taskId, parsed, proofs)
            journal.write(record(taskId, id, playlistUrl(id), 3, ReplaySegmentManifest.encode(proofs)))
            // A26/A06：已下载分片被外部删除。
            assertTrue(File(files.segmentsDirectory(taskId), "2.ts").delete())

            val coordinator = coordinator(server)
            coordinator.restore()
            assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
            assertEquals(ReplayResumeStatus.Available, coordinator.checkResumable(taskId, id).status)
            server.resetCounters()
            coordinator.submit(source(id)) {}
            val saved = coordinator.execute(taskId)
            assertTrue(saved is ReplayDownloadState.Saved)
            assertEquals(
                setOf(segmentPath(id, 2)),
                segmentRequests(server).map { it.path }.toSet(),
            )
            assertEquals(1, segmentRequests(server).size)
        } finally {
            server.close()
        }
    }

    @Test
    fun playlistShrinkDropsStaleSegmentAndReusesRemainingOnResume() = runBlocking {
        val server = DeviceHlsHttpServer()
        val id = liveId("shrink")
        val taskId = "replay-$id"
        createdTasks += taskId
        try {
            journal.clear()
            val payloads = (0..2).map { tsPackets(2, it + 29) }
            val oldPlaylist = playlistText(id, 3)
            val parsed = parsePlaylist(oldPlaylist, id)
            server.handler = okHandler(id, payloads, oldPlaylist)
            val proofs = ConcurrentHashMap<Int, ReplaySegmentProof>()
            downloadSegments(server, taskId, parsed, proofs)
            journal.write(record(taskId, id, playlistUrl(id), 3, ReplaySegmentManifest.encode(proofs)))

            val coordinator = coordinator(server)
            coordinator.restore()
            assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
            val shrunk = playlistText(id, 2)
            server.resetCounters()
            server.handler = okHandler(id, payloads, shrunk)
            coordinator.submit(source(id)) {}
            val saved = coordinator.execute(taskId)
            assertTrue(saved is ReplayDownloadState.Saved)
            assertFalse("播放列表不再包含的分片应清理", File(files.segmentsDirectory(taskId), "2.ts").exists())
            assertTrue("剩余有效分片应复用，不重新请求", segmentRequests(server).isEmpty())
        } finally {
            server.close()
        }
    }

    @Test
    fun cancelAndTargetReplacementDoNotCorruptNewTask() = runBlocking {
        val server = DeviceHlsHttpServer()
        val idA = liveId("cancelA")
        val idB = liveId("cancelB")
        val taskA = "replay-$idA"
        val taskB = "replay-$idB"
        createdTasks += taskA
        createdTasks += taskB
        try {
            journal.clear()
            val coordinator = coordinator(server)
            coordinator.submit(source(idA)) {}
            assertTrue(coordinator.state.value is ReplayDownloadState.Working)
            // A24：运行中不能被另一任务替换。
            val replaced = runCatching { coordinator.submit(source(idB)) {} }
            assertTrue(replaced.exceptionOrNull() is ReplayDownloadException)
            assertTrue((coordinator.state.value as ReplayDownloadState.Working).id == taskA)

            // A22：重复取消标记幂等；其他任务 ID 的取消不影响当前任务。
            coordinator.markCancelling(taskA)
            coordinator.markCancelling(taskA)
            coordinator.markCancelling(taskB)
            assertEquals(true, (coordinator.state.value as ReplayDownloadState.Working).cancelling)

            // A23：完成先到，取消请求不得把已保存结果改写为取消。
            coordinator.complete(taskA, ReplayDownloadState.Saved(taskA, "asset-a", "回放", 100L))
            coordinator.markCancelling(taskA)
            assertTrue(coordinator.state.value is ReplayDownloadState.Saved)

            // 任务结束后可以切换到另一任务；旧任务取消不会命中新任务。
            coordinator.submit(source(idB)) {}
            assertTrue((coordinator.state.value as ReplayDownloadState.Working).id == taskB)
            coordinator.markCancelling(taskA)
            assertEquals(false, (coordinator.state.value as ReplayDownloadState.Working).cancelling)
            coordinator.complete(taskB, ReplayDownloadState.Cancelled(taskB))
            assertTrue(coordinator.state.value is ReplayDownloadState.Cancelled)
        } finally {
            server.close()
        }
    }

    private class PassThroughRemuxer : ReplayRemuxer {
        override val engineName: String = "test-remuxer"

        override suspend fun remux(
            source: File,
            target: File,
            onProgress: (RemuxProgress) -> Unit,
        ): RemuxResult {
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
            onProgress(RemuxProgress.Verifying)
            val bytes = target.length()
            return RemuxResult(
                output = target,
                durationUs = 2_000_000L,
                outputBytes = bytes,
                elapsedMs = 1L,
                tracks = emptyList(),
            )
        }
    }

    private class RecordingVideoAssets : VideoAssets {
        var lastAssetId: String = ""
        private val assets = LinkedHashMap<String, VideoAsset>()

        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("未启用")

        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("未启用")

        override suspend fun verify(id: String): VideoAsset? = assets[id]

        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset {
            lastAssetId = "network-asset-${assets.size + 1}"
            val asset = VideoAsset(
                id = lastAssetId,
                fingerprint = "fp-$lastAssetId",
                access = VideoAssetAccess.File(file.absolutePath),
                metadata = VideoMetadata(
                    displayName = displayName,
                    durationUs = 2_000_000L,
                    rotationDegrees = 0,
                    displayWidth = 1280,
                    displayHeight = 720,
                    frameRate = 30f,
                    containerMime = "video/mp4",
                    videoMime = VideoMetadata.MIME_VIDEO_AVC,
                    audioMime = null,
                    hasAudio = false,
                    sizeBytes = file.length(),
                    hdr = false,
                    seekable = true,
                    modifiedMs = 0L,
                ),
                sourceId = sourceId,
            )
            assets[asset.id] = asset
            return asset
        }

        override suspend fun remove(id: String) {
            assets.remove(id)
        }

        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null

        override suspend fun lease(id: String): VideoLease? = null
    }
}
