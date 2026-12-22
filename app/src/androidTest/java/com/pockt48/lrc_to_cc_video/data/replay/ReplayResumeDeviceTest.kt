package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.RemuxResult
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayRemuxer
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * D3-06 真机续传判定：使用真实 journal / 分片目录与协调器状态，
 * 验证只有来源、状态与分片全部匹配才允许“继续下载”。
 */
@RunWith(AndroidJUnit4::class)
class ReplayResumeDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val files = ReplayDownloadFiles(context)
    private val journal = ReplayDownloadJournal(context)
    private val liveId = "d303-resume-${UUID.randomUUID()}"
    private val taskId = "replay-$liveId"

    @After
    fun cleanUp() {
        runCatching { files.deleteTask(taskId) }
        runCatching { journal.clear() }
    }

    private fun record(
        recordLiveId: String = liveId,
        status: String = ReplayDownloadJournal.ACTIVE,
    ) = ReplayDownloadJournal.Record(
        id = taskId,
        liveId = recordLiveId,
        playlistUrl = "https://idol-vod.48.cn/$liveId/index.m3u8",
        title = "续传样例",
        streamerName = "主播",
        startedAtMs = 0L,
        segmentCount = 2,
        completedSegments = 1,
        status = status,
    )

    private fun validSegment() = ByteArray(188).also { it[0] = 0x47 }

    private fun coordinator(): ReplayDownloadCoordinator = ReplayDownloadCoordinator(
        journal = journal,
        files = files,
        remuxer = object : ReplayRemuxer {
            override val engineName: String = "unused"
            override suspend fun remux(
                source: File,
                target: File,
                onProgress: (RemuxProgress) -> Unit,
            ): RemuxResult = error("续传判定不应触发 remux")
        },
        assets = object : VideoAssets {
            override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
                error("unused")
            override suspend fun reauthorize(
                id: String,
                uri: String,
                onProgress: (ImportVideoProgress) -> Unit,
            ): VideoAsset = error("unused")
            override suspend fun verify(id: String): VideoAsset? = null
            override suspend fun remove(id: String) = Unit
            override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset = error("unused")
            override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
            override suspend fun lease(id: String): VideoLease? = null
        },
        client = OkHttpClient(),
    )

    @Test
    fun resumeRequiresMatchingStateJournalSourceAndValidSegments() = runBlocking {
        journal.clear()
        val segments = files.segmentsDirectory(taskId).apply { mkdirs() }
        File(segments, "0.ts").writeBytes(validSegment())
        journal.write(record())

        val coordinator = coordinator()
        coordinator.restore()
        val restored = coordinator.state.value
        assertTrue(restored is ReplayDownloadState.Interrupted && restored.resumable)

        // 状态、journal、来源与分片全部匹配：唯一允许续传的组合。
        assertEquals(ReplayResumeStatus.Available, coordinator.checkResumable(taskId, liveId).status)
        // 其他回放/项目不得接管同一任务。
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, "other-live").status)

        // 截断分片：即使状态与 journal 匹配也必须重新解析，不能显示继续下载。
        File(segments, "1.ts").writeBytes(ByteArray(100).also { it[0] = 0x47 })
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, liveId).status)
        File(segments, "1.ts").delete()

        // 非 TS 同步字节同样拒绝。
        File(segments, "1.ts").writeBytes(ByteArray(188))
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, liveId).status)
        File(segments, "1.ts").delete()

        // 分片数量超过 journal 记录。
        journal.write(record().copy(segmentCount = 1))
        File(segments, "1.ts").writeBytes(validSegment())
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, liveId).status)
        File(segments, "1.ts").delete()
        journal.write(record())

        // journal 来源不一致：拒绝续传。
        journal.write(record(recordLiveId = "another-live"))
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, liveId).status)

        // journal 丢失：拒绝续传。
        journal.clear()
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, liveId).status)
    }
}
