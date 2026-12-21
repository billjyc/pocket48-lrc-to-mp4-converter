package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.RemuxResult
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayRemuxer
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * P0-02 共享回放下载的可控服务并发验收。
 * 使用本地拦截的 HLS 播放列表与分片，不访问真实直播服务，统计提交/启动/素材登记次数。
 */
@RunWith(AndroidJUnit4::class)
class SharedReplayDownloadDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = ReplayDownloadFiles(context)
    private val journal = ReplayDownloadJournal(context)
    private val liveId = "ue100d-${UUID.randomUUID()}"
    private val playlistUrl = "https://idol-vod.48.cn/ue100d/$liveId/index.m3u8"
    private val assets = CountingVideoAssets()
    private val remuxer = PassThroughRemuxer()

    private val client = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request()
            val path = request.url.encodedPath
            val body = if (path.endsWith(".m3u8")) {
                """
                #EXTM3U
                #EXT-X-TARGETDURATION:2
                #EXTINF:2.0,
                segment-0.ts
                #EXT-X-ENDLIST
                """.trimIndent()
            } else {
                "fake-ts-payload-${request.url.encodedPath}"
            }
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(body.toResponseBody("application/octet-stream".toMediaType()))
                .build()
        }
        .build()

    private val coordinator = ReplayDownloadCoordinator(journal, files, remuxer, assets, client)

    @After
    fun cleanUp() {
        runCatching { files.deleteTask(coordinator.taskId(liveId)) }
        runCatching { journal.clear() }
    }

    @Test
    fun concurrentSubmitsFromTwoEntriesStartOneTaskRegisterOnceAndRecoverAfterAssetRemoval() = runBlocking {
        journal.clear()
        val source = ReplayMediaSource(
            liveId = liveId,
            playlistUrl = playlistUrl,
            title = "并发样例",
            streamerName = "主播",
            startedAtMs = 0L,
        )
        val startedServices = mutableListOf<String>()
        val startService: (String) -> Unit = { startedServices += it }

        // 普通编辑与 AI 两个入口同时提交同一来源：只启动一个下载任务。
        coroutineScope {
            listOf(
                async { coordinator.submit(source, startService) },
                async { coordinator.submit(source, startService) },
            ).awaitAll()
        }
        assertEquals("同一来源只允许一个有效下载任务", listOf(coordinator.taskId(liveId)), startedServices)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)

        // 服务执行一次完整链路：仅登记一次素材。
        val saved = coordinator.execute(coordinator.taskId(liveId))
        assertTrue("下载应完成：$saved", saved is ReplayDownloadState.Saved)
        assertEquals("完整链路只能登记一份素材", 1, assets.adoptCalls)
        assertTrue(assets.savedFileExisted)

        // 另一入口在完成后再次提交：复用有效素材，不重新启动下载或重复登记。
        coordinator.submit(source, startService)
        assertEquals(1, startedServices.size)
        assertEquals(1, assets.adoptCalls)
        assertTrue(coordinator.state.value is ReplayDownloadState.Saved)

        // 素材被删除/失效后允许重新下载，仍然只登记一份新素材。
        assets.unavailable.add(assets.lastAssetId)
        coordinator.submit(source, startService)
        assertEquals(2, startedServices.size)
        val savedAgain = coordinator.execute(coordinator.taskId(liveId))
        assertTrue("失效后重新下载应完成：$savedAgain", savedAgain is ReplayDownloadState.Saved)
        assertEquals(2, assets.adoptCalls)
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

    private class CountingVideoAssets : VideoAssets {
        var adoptCalls = 0
        var savedFileExisted = false
        var lastAssetId: String = ""
        val unavailable = mutableSetOf<String>()
        private val assets = LinkedHashMap<String, VideoAsset>()

        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("未启用")

        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("未启用")

        override suspend fun verify(id: String): VideoAsset? = assets[id]?.let { asset ->
            if (id in unavailable) asset.copy(access = VideoAssetAccess.Unavailable) else asset
        }

        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset {
            adoptCalls += 1
            savedFileExisted = file.isFile && file.length() > 0L
            lastAssetId = "shared-asset-$adoptCalls"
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
