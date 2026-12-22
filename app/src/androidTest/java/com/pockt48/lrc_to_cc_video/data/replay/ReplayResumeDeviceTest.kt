package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.RemuxResult
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeStatus
import com.pockt48.lrc_to_cc_video.domain.model.ReplaySegment
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayRemuxer
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * D3-06 真机续传判定：使用真实 journal / 分片目录与协调器状态，
 * 验证只有来源、状态、结构有效且权威完整性清单匹配时才允许“继续下载”。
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
        segmentCount: Int = 2,
        manifest: String = "",
    ) = ReplayDownloadJournal.Record(
        id = taskId,
        liveId = recordLiveId,
        playlistUrl = "https://idol-vod.48.cn/$liveId/index.m3u8",
        title = "续传样例",
        streamerName = "主播",
        startedAtMs = 0L,
        segmentCount = segmentCount,
        completedSegments = 1,
        status = status,
        segmentManifest = manifest,
    )

    private fun validSegment(packets: Int = 2): ByteArray =
        ByteArray(188 * packets).also { bytes ->
            var offset = 0
            while (offset < bytes.size) {
                bytes[offset] = 0x47
                offset += 188
            }
        }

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

    private fun segmentFor(index: Int, url: String, mediaSequence: Long = index.toLong()): ReplaySegment =
        ReplaySegment(
            index = index,
            url = url,
            durationMs = 1_000L,
            sourceFingerprint = requireNotNull(ReplaySegmentIdentity.fingerprint(url)),
            mediaSequence = mediaSequence,
        )

    private fun defaultSegment(index: Int): ReplaySegment =
        segmentFor(index, "https://idol-vod.48.cn/vod/$taskId/$index.ts")

    private fun manifestFor(vararg files: Pair<Int, File>): String =
        ReplaySegmentManifest.encode(
            files.associate { (index, file) ->
                index to requireNotNull(ReplaySegmentManifest.proofFor(file, defaultSegment(index)))
            },
        )

    @Test
    fun resumeRequiresValidStructureIndexesAndAuthoritativeIntegrityEvidence() = runBlocking {
        journal.clear()
        val segments = files.segmentsDirectory(taskId).apply { mkdirs() }
        val segmentFile = File(segments, "0.ts").apply { writeBytes(validSegment()) }
        journal.write(record(manifest = manifestFor(0 to segmentFile)))

        val coordinator = coordinator()
        coordinator.restore()
        val restored = coordinator.state.value
        assertTrue(restored is ReplayDownloadState.Interrupted && restored.resumable)

        // 状态、journal、来源、结构有效且权威摘要匹配：唯一允许续传的组合。
        assertEquals(ReplayResumeStatus.Available, coordinator.checkResumable(taskId, liveId).status)
        // 其他回放/项目不得接管同一任务。
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, "other-live").status)

        // 后续 TS 包同步字节损坏（首字节仍合法）必须拒绝。
        val corrupt = validSegment()
        corrupt[188] = 0x00
        segmentFile.writeBytes(corrupt)
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, liveId).status)

        // 完整包边界截断：长度仍为 188 整数倍，但权威长度/摘要不匹配。
        segmentFile.writeBytes(validSegment(packets = 1))
        val truncated = coordinator.checkResumable(taskId, liveId)
        assertEquals(ReplayResumeStatus.NeedsReparse, truncated.status)
        assertEquals("integrity_mismatch", truncated.reason)

        // 非整包长度截断。
        segmentFile.writeBytes(ByteArray(100).also { it[0] = 0x47 })
        assertEquals("truncated_segment", coordinator.checkResumable(taskId, liveId).reason)

        // 恢复合法分片后验证校验后内容变化（同长度不同字节）被摘要检测。
        segmentFile.writeBytes(validSegment())
        assertEquals(ReplayResumeStatus.Available, coordinator.checkResumable(taskId, liveId).status)
        val changed = validSegment()
        changed[changed.lastIndex] = 0x01
        segmentFile.writeBytes(changed)
        val mismatch = coordinator.checkResumable(taskId, liveId)
        assertEquals(ReplayResumeStatus.NeedsReparse, mismatch.status)
        assertEquals("integrity_mismatch", mismatch.reason)
        segmentFile.writeBytes(validSegment())

        // 非法索引文件名与越界索引。
        val badName = File(segments, "01.ts").apply { writeBytes(validSegment(packets = 1)) }
        assertEquals("invalid_segment_name", coordinator.checkResumable(taskId, liveId).reason)
        badName.delete()
        val outOfRange = File(segments, "5.ts").apply { writeBytes(validSegment(packets = 1)) }
        assertEquals("invalid_segment_index", coordinator.checkResumable(taskId, liveId).reason)
        outOfRange.delete()

        // 缺少权威完整性清单（如旧版本记录）：结构有效但必须保守判定为不可续传。
        journal.write(record(manifest = ""))
        val unconfirmed = coordinator.checkResumable(taskId, liveId)
        assertEquals(ReplayResumeStatus.NeedsReparse, unconfirmed.status)
        assertEquals("integrity_unconfirmed", unconfirmed.reason)

        // journal 来源不一致 / 丢失：拒绝续传。
        val goodManifest = manifestFor(0 to segmentFile)
        journal.write(record(recordLiveId = "another-live", manifest = goodManifest))
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, liveId).status)
        journal.clear()
        assertEquals(ReplayResumeStatus.NeedsReparse, coordinator.checkResumable(taskId, liveId).status)
    }

    @Test
    fun submitRevalidatesBeforeExecutionWithoutDeletingChangedSegments() = runBlocking {
        journal.clear()
        val segments = files.segmentsDirectory(taskId).apply { mkdirs() }
        val segmentFile = File(segments, "0.ts").apply { writeBytes(validSegment()) }
        journal.write(record(manifest = manifestFor(0 to segmentFile)))
        val coordinator = coordinator()
        coordinator.restore()
        assertEquals(ReplayResumeStatus.Available, coordinator.checkResumable(taskId, liveId).status)

        // 打开详情校验通过后，文件发生变化；实际执行续传前必须再次校验并拒绝。
        val changed = validSegment()
        changed[changed.lastIndex] = 0x02
        segmentFile.writeBytes(changed)
        val source = ReplayMediaSource(
            liveId = liveId,
            playlistUrl = "https://idol-vod.48.cn/$liveId/index.m3u8",
            title = "续传样例",
            streamerName = "主播",
            startedAtMs = 0L,
        )
        try {
            coordinator.submit(source) {}
            fail("分片完整性校验失败时不得开始续传")
        } catch (_: ReplayDownloadException) {
            // expected
        }
        // 不删除已存在分片、不覆盖当前状态，由用户确认重新解析/下载。
        assertTrue(segmentFile.isFile)
        assertTrue(coordinator.state.value is ReplayDownloadState.Interrupted)
        assertFalse(coordinator.hasWork(taskId))
    }

    @Test
    fun concurrentSegmentProofsAreMergedWithoutLosingOtherProofs() = runBlocking {
        journal.clear()
        journal.write(record(segmentCount = 3, manifest = ""))
        val coordinator = coordinator()
        val segmentsDir = files.segmentsDirectory(taskId).apply { mkdirs() }
        val segments = (0..2).map { index ->
            segmentFor(
                index = index,
                url = "https://idol-vod.48.cn/vod/$taskId/variant-$index.ts?token=signed-$index",
                mediaSequence = 10L + index,
            )
        }
        val segmentFiles = segments.map { segment ->
            File(segmentsDir, "${segment.index}.ts").apply { writeBytes(validSegment(packets = segment.index + 1)) }
        }
        coroutineScope {
            segments.zip(segmentFiles).map { (segment, file) ->
                async(Dispatchers.IO) { coordinator.recordSegmentProof(taskId, 3, segment, file) }
            }.awaitAll()
        }
        val stored = requireNotNull(journal.read())
        val proofs = ReplaySegmentManifest.decode(stored.segmentManifest)
        assertEquals(setOf(0, 1, 2), proofs.keys)
        segments.forEach { segment ->
            val proof = requireNotNull(proofs[segment.index])
            assertTrue(ReplaySegmentIdentity.matchesSource(proof, segment))
            assertEquals(segment.index, proof.index)
        }
        assertEquals(3, stored.completedSegments)
        assertFalse(stored.segmentManifest.contains("token=signed"))
    }
}
