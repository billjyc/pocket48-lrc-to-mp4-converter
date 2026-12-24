package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiClipStoresTest {
    private val root: File = Files.createTempDirectory("ai-clip-stores").toFile()
    private val scopeA = AiAccountScope.of(requireNotNull(com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress.parse("https://api.example.com")), "alice")
    private val scopeB = AiAccountScope.of(requireNotNull(com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress.parse("https://api.example.com")), "bob")

    @After
    fun cleanup() {
        root.deleteRecursively()
    }

    private fun clip() = AiClipSnapshot(
        clipId = "job:h1",
        jobId = "job",
        highlightId = "h1",
        title = "标题",
        category = "emotion",
        score = 85,
        reason = "理由",
        evidenceExcerpt = "摘录",
        source = AiSourceIdentity("local", "fp", 732_405L),
        assetId = "asset-1",
        sourceName = "12min.mp4",
        range = AiTimeRange(324_823, 366_520),
        original = AiTimeRange(324_000, 366_000),
        edited = true,
        sourceResultVersion = 2L,
        danmaku = AiClipDanmaku(2_500L, listOf(AiDanmakuItem("d1", 1_000L, "昵称", "文本"))),
        style = VideoStyle(
            size = VideoSize.PORTRAIT_MEDIUM,
            background = VideoStyle.BLUE,
            text = DanmuTextStyle(
                fontSizePx = 30,
                family = CommentFont.Serif,
                nicknameColor = 0xff112233.toInt(),
                messageColor = 0xff445566.toInt(),
                nicknameFormat = TextFormat(bold = true, italic = true),
                messageFormat = TextFormat(underline = true),
            ),
            row = 70,
            visible = 5,
            animationMs = 500,
            offsetMs = 2_500,
            durationMs = 732_405,
            customBackground = CustomBackground(
                BackgroundImage("img-1", 1280, 720),
                NormalizedRect(0.1f, 0.1f, 0.9f, 0.9f),
                "模板图",
            ),
            solidRegion = NormalizedRect(0f, 0.2f, 1f, 0.9f),
            videoRegion = NormalizedRect(0f, 0f, 1f, 0.8f),
            videoFitMode = VideoFitMode.Crop,
            videoKeepAudio = false,
        ),
        frameRateFps = 30,
        mode = ExportMode.Composition,
        outputFolder = "直播弹幕",
        createdAtMs = 7L,
    )

    @Test
    fun reviewStoreRoundTripsIsolatesAccountsAndFailsClosedOnCorruption() = runTest {
        val store = FileAiHighlightReviewStore(root, StandardTestDispatcher(testScheduler))
        val source = AiSourceIdentity("local", "fp", 901_000L)
        val reviews = listOf(
            AiHighlightReview(
                highlightId = "h1", original = AiTimeRange(11_000, 41_000), edited = AiTimeRange(12_000, 20_000),
                status = AiReviewStatus.Adopted, sourceResultVersion = 2, updatedAtMs = 5,
            ),
            AiHighlightReview(
                highlightId = "h2", original = AiTimeRange(50_000, 60_000),
                status = AiReviewStatus.Rejected, sourceResultVersion = 2, updatedAtMs = 6,
            ),
        )
        assertTrue(store.load(scopeA, "job") is AiHighlightReviewLoad.Missing)
        val danmaku = com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku.Inline(
            offsetMs = 2_500L,
            items = listOf(AiDanmakuItem("d1", 1_000L, "昵称", "文本")),
        )
        store.save(scopeA, "job", source, reviews, danmaku)
        val loaded = store.load(scopeA, "job")
        assertTrue(loaded is AiHighlightReviewLoad.Found)
        loaded as AiHighlightReviewLoad.Found
        assertEquals(source, loaded.source)
        assertEquals(reviews, loaded.reviews)
        assertEquals(danmaku, loaded.danmaku)

        // 账号隔离：其他账号读不到 alice 的审核记录。
        assertTrue(store.load(scopeB, "job") is AiHighlightReviewLoad.Missing)

        // 文件损坏必须 fail-closed 为 Unreadable，不得当成空记录覆盖。
        val file = File(File(root, sha256Hex(scopeA.key())), "${sha256Hex("job")}.json")
        file.writeText("{broken")
        assertTrue(store.load(scopeA, "job") is AiHighlightReviewLoad.Unreadable)

        // 记录 job_id 不匹配也视为不可读。
        file.writeText(AiClipCodec.encodeReviews("other-job", source, reviews))
        assertTrue(store.load(scopeA, "job") is AiHighlightReviewLoad.Unreadable)
    }

    @Test
    fun reviewStorePersistsCloudMetadataAndDecodesLegacyFiles() = runTest {
        val store = FileAiHighlightReviewStore(root, StandardTestDispatcher(testScheduler))
        val source = AiSourceIdentity("local", "fp", 901_000L)
        val pending = AiHighlightReview(
            highlightId = "h1",
            original = AiTimeRange(11_000, 41_000),
            edited = AiTimeRange(12_000, 30_000),
            status = AiReviewStatus.Adopted,
            sourceResultVersion = 3,
            updatedAtMs = 7,
            reviewVersion = 2,
            baseResultVersion = 2,
            pendingSync = true,
            pendingRequestId = "op-1",
        )
        store.save(scopeA, "job-meta", source, listOf(pending))
        val loaded = store.load(scopeA, "job-meta")
        assertTrue(loaded is AiHighlightReviewLoad.Found)
        assertEquals(listOf(pending), (loaded as AiHighlightReviewLoad.Found).reviews)

        // 旧版本文件缺少同步字段时保持可读并默认未同步版本 0。
        val legacy = File(File(root, sha256Hex(scopeA.key())), "${sha256Hex("job-legacy")}.json")
        legacy.parentFile?.mkdirs()
        legacy.writeText(
            """{"version":1,"job_id":"job-legacy","source_id":"local","source_fingerprint":"fp","duration_ms":901000,"reviews":[{"highlight_id":"h1","original_start_ms":11000,"original_end_ms":41000,"edited_start_ms":12000,"edited_end_ms":30000,"status":"adopted","source_result_version":2,"updated_at_ms":5}]}""",
            Charsets.UTF_8,
        )
        val old = store.load(scopeA, "job-legacy") as AiHighlightReviewLoad.Found
        assertEquals(0L, old.reviews.single().reviewVersion)
        assertEquals(0L, old.reviews.single().baseResultVersion)
        assertFalse(old.reviews.single().pendingSync)
        assertNull(old.reviews.single().pendingRequestId)
        assertEquals(AiTimeRange(12_000, 30_000), old.reviews.single().edited)
    }

    @Test
    fun reviewStoreStaleEarlierWriteCannotOverwriteNewerFile() = runTest {
        val dispatcher = QueueDispatcher()
        val store = FileAiHighlightReviewStore(root, dispatcher)
        val source = AiSourceIdentity("local", "fp", 901_000L)
        val oldReviews = listOf(
            AiHighlightReview(
                highlightId = "h1",
                original = AiTimeRange(11_000, 41_000),
                edited = AiTimeRange(1_500, 4_500),
                status = AiReviewStatus.Adopted,
                sourceResultVersion = 2,
                updatedAtMs = 5,
            ),
        )
        val newReviews = listOf(
            oldReviews.single().copy(edited = AiTimeRange(1_700, 4_300), updatedAtMs = 9),
        )
        // 先发起旧保存（获得更早序号），再发起新保存；让新保存先完成写入。
        val oldSave = async(start = CoroutineStart.UNDISPATCHED) {
            store.save(scopeA, "job-race", source, oldReviews, null)
        }
        val newSave = async(start = CoroutineStart.UNDISPATCHED) {
            store.save(scopeA, "job-race", source, newReviews, null)
        }
        assertEquals(2, dispatcher.pending)
        dispatcher.runLatest()
        dispatcher.runLatest()
        runCurrent()
        oldSave.await()
        newSave.await()

        val loaded = FileAiHighlightReviewStore(root, StandardTestDispatcher(testScheduler))
            .load(scopeA, "job-race")
        assertTrue(loaded is AiHighlightReviewLoad.Found)
        assertEquals(AiTimeRange(1_700, 4_300), (loaded as AiHighlightReviewLoad.Found).reviews.single().edited)
    }

    private class QueueDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()

        val pending: Int
            get() = tasks.size

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.addLast(block)
        }

        fun runLatest() {
            tasks.removeLast().run()
        }
    }

    @Test
    fun queueStoreRoundTripsFullSnapshotAndFailsClosedOnCorruption() = runTest {
        val store = FileAiClipQueueStore(root, StandardTestDispatcher(testScheduler))
        val queue = AiClipExportQueue(
            jobId = "job",
            warningAccepted = true,
            items = listOf(
                AiClipExportItem(
                    clip = clip(),
                    status = AiClipExportStatus.Succeeded,
                    progress = 100,
                    stage = null,
                    filename = "out.mp4",
                    outputUri = "content://media/1",
                    retryable = false,
                    exportTaskId = "task-1",
                    updatedAtMs = 11,
                ),
                AiClipExportItem(
                    clip = clip().copy(clipId = "job:h2", highlightId = "h2", edited = false),
                    status = AiClipExportStatus.Failed,
                    progress = 42,
                    stage = ExportStage.Encoding,
                    message = "渲染失败",
                    retryable = true,
                    exportTaskId = "task-2",
                    updatedAtMs = 12,
                ),
            ),
            updatedAtMs = 13,
        )
        assertTrue(store.load(scopeA, "job") is AiClipQueueLoad.Missing)
        store.save(scopeA, queue)
        val loaded = store.load(scopeA, "job")
        assertTrue(loaded is AiClipQueueLoad.Found)
        loaded as AiClipQueueLoad.Found
        assertEquals(queue, loaded.queue)
        // 完整样式字段往返后仍可用于生成计划。
        assertEquals(clip(), loaded.queue.items.first().clip)
        assertTrue(store.load(scopeB, "job") is AiClipQueueLoad.Missing)

        val file = File(File(root, sha256Hex(scopeA.key())), "${sha256Hex("job")}.json")
        file.writeText("[]")
        assertTrue(store.load(scopeA, "job") is AiClipQueueLoad.Unreadable)
    }
}
