package com.pockt48.lrc_to_cc_video.data.ai.export

import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.data.ai.store.sha256Hex
import com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession
import com.pockt48.lrc_to_cc_video.data.export.ExportStopReason
import com.pockt48.lrc_to_cc_video.domain.ai.AiClipPlanFactory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipAuthorizeResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExportAuthorizer
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueStore
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiClipExportCoordinatorTest {
    private val scope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "demo")
    private val otherScope = AiAccountScope.of(requireNotNull(AiServiceAddress.parse("https://api.example.com")), "other")

    @Test
    fun productionAuthorizerAllowsValidClipsWithoutConfirmation() = runTest {
        val authorizer = ExportAuthorizationClipAuthorizer()
        for (fps in listOf(24, 25, 30, 50, 60)) {
            val plan = AiClipPlanFactory.build(clip().copy(frameRateFps = fps), asset(), PrepareExportUseCase())
            assertEquals(fps, plan.frameRateFps)
            val result = authorizer.authorize(plan, warningAccepted = false)
            assertEquals(AiClipAuthorizeResult.Allowed(null), result)
            val invalid = plan.copy(frameRateAuthorized = false)
            assertTrue(authorizer.authorize(invalid, warningAccepted = true) is AiClipAuthorizeResult.Denied)
        }
    }

    private fun metadata() = VideoMetadata(
        displayName = "12min.mp4", durationUs = 732_405_000L, rotationDegrees = 0,
        displayWidth = 540, displayHeight = 960, frameRate = 30f, containerMime = "video/mp4",
        videoMime = VideoMetadata.MIME_VIDEO_AVC, audioMime = VideoMetadata.MIME_AUDIO_AAC, hasAudio = true,
        sizeBytes = 100L, hdr = false, seekable = true, modifiedMs = 0L,
    )

    private fun asset(meta: VideoMetadata = metadata(), fingerprint: String = "fp-1") = VideoAsset(
        id = "asset-1", fingerprint = fingerprint, access = VideoAssetAccess.Uri("content://v/1"), metadata = meta,
    )

    private fun clip(id: String = "job:h1", title: String = "第一段") = AiClipSnapshot(
        clipId = id, jobId = "job", highlightId = id.substringAfter(':'), title = title,
        category = "emotion", score = 85, reason = "理由", evidenceExcerpt = null,
        source = AiSourceIdentity("local", "fp-1", 732_405L), assetId = "asset-1", sourceName = "12min.mp4",
        range = AiTimeRange(324_823, 366_520), original = AiTimeRange(324_823, 366_520), edited = false,
        sourceResultVersion = 2L,
        danmaku = AiClipDanmaku(2_500L, listOf(AiDanmakuItem("d1", 323_000L, "观众", "文本"))),
        style = com.pockt48.lrc_to_cc_video.domain.ai.AiClipStyleRules.clipsStyle(metadata(), 2_500, 732_405),
        frameRateFps = 30, mode = ExportMode.Composition, outputFolder = "直播弹幕", createdAtMs = 1L,
    )

    private class FakeExportRepository : ExportRepository {
        private val flow = MutableStateFlow<ExportState>(ExportState.Idle)
        override val state: StateFlow<ExportState> = flow
        val plans = mutableListOf<ExportPlan>()
        val cancelled = mutableListOf<String>()
        var submitError: Exception? = null
        var submitGate: CompletableDeferred<Unit>? = null
        var counter = 0

        override suspend fun restore() = Unit

        override suspend fun submit(plan: ExportPlan) {
            submitError?.let { error ->
                submitError = null
                throw error
            }
            val id = "task-${++counter}"
            plans += plan
            flow.value = ExportState.Working(id, progress = 0, stage = ExportStage.Preparing)
            submitGate?.let { gate ->
                submitGate = null
                gate.await()
            }
        }

        override fun cancel(id: String) {
            cancelled += id
        }

        fun progress(id: String, progress: Int, stage: ExportStage = ExportStage.Encoding) {
            flow.value = ExportState.Working(id, progress = progress, stage = stage)
        }

        fun complete(state: ExportState) {
            flow.value = state
        }
    }

    private class MemoryQueueStore : AiClipQueueStore {
        private val map = mutableMapOf<String, AiClipExportQueue>()
        var unreadable = false
        var saveError: Exception? = null
        var saveGate: CompletableDeferred<Unit>? = null
        var saveCount = 0
        private fun key(scope: AiAccountScope, jobId: String) = "${scope.server.baseUrl}\n${scope.account}\n$jobId"
        override suspend fun load(scope: AiAccountScope, jobId: String): AiClipQueueLoad {
            if (unreadable) return AiClipQueueLoad.Unreadable
            return map[key(scope, jobId)]?.let { AiClipQueueLoad.Found(it) } ?: AiClipQueueLoad.Missing
        }

        override suspend fun save(scope: AiAccountScope, queue: AiClipExportQueue) {
            saveGate?.let { gate ->
                saveGate = null
                gate.await()
            }
            saveError?.let { error ->
                saveError = null
                throw error
            }
            map[key(scope, queue.jobId)] = queue
            saveCount++
        }

        fun put(scope: AiAccountScope, queue: AiClipExportQueue) {
            map[key(scope, queue.jobId)] = queue
        }

        fun get(scope: AiAccountScope, jobId: String): AiClipExportQueue? = map[key(scope, jobId)]
    }

    private class FakeAuthorizer : AiClipExportAuthorizer {
        var result: (ExportPlan, Boolean) -> AiClipAuthorizeResult = { _, _ -> AiClipAuthorizeResult.Allowed(null) }
        var gate: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<Pair<ExportPlan, Boolean>>()
        override suspend fun authorize(plan: ExportPlan, warningAccepted: Boolean): AiClipAuthorizeResult {
            calls += plan to warningAccepted
            gate?.let { deferred ->
                gate = null
                deferred.await()
            }
            return result(plan, warningAccepted)
        }
    }

    private class FakeClipAssets(var asset: VideoAsset? = null) : VideoAssets {
        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("未使用")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("未使用")
        override suspend fun verify(id: String): VideoAsset? = asset?.takeIf { it.id == id }
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String): VideoLease? = null
        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset = error("未使用")
    }

    private class Holder(
        val exports: FakeExportRepository,
        val authorizer: FakeAuthorizer,
        val assets: FakeClipAssets,
        val store: MemoryQueueStore,
        val coordinator: AiClipExportCoordinator,
    )

    private fun kotlinx.coroutines.test.TestScope.build(
        foreground: ExportForegroundSession = ExportForegroundSession(),
    ): Holder {
        val exports = FakeExportRepository()
        val authorizer = FakeAuthorizer()
        val assets = FakeClipAssets(asset())
        val store = MemoryQueueStore()
        var clock = 1_000L
        val coordinator = AiClipExportCoordinator(
            exports = exports,
            assets = assets,
            prepare = PrepareExportUseCase(),
            authorizer = authorizer,
            store = store,
            taskScope = backgroundScope,
            clock = { clock++ },
            foreground = foreground,
        )
        return Holder(exports, authorizer, assets, store, coordinator)
    }

    @Test
    fun systemInterruptionStopsRemainingClipsAndKeepsSucceededFile() = runTest {
        val session = ExportForegroundSession().apply {
            attachHost()
            onActivityResumed()
            setProgressUiReady(true)
        }
        val h = build(foreground = session)
        val clips = listOf(clip("job:h1", "第一段"), clip("job:h2", "第二段"), clip("job:h3", "第三段"))

        h.coordinator.start(scope, "job", clips, acceptWarning = false)
        val runId = requireNotNull(session.currentRunId())
        pump()
        assertEquals(1, h.exports.plans.size)
        h.exports.complete(ExportState.Saved("task-1", "content://saved/1", "one.mp4"))
        pump()
        assertEquals(2, h.exports.plans.size)

        // 切后台/锁屏：停止当前片段且不得启动第三段；已成功片段保留。
        session.onActivityPaused()
        session.onActivityStopped(changingConfigurations = false)
        pump()
        assertTrue(h.exports.cancelled.contains("task-2"))
        h.exports.complete(ExportState.Interrupted("task-2"))
        pump()

        assertEquals(2, h.exports.plans.size)
        assertEquals(ExportStopReason.LeftForeground, session.stopReasonFor(runId))
        assertNull(session.currentRunId())
        val queue = requireNotNull(h.store.get(scope, "job"))
        assertEquals(AiClipExportStatus.Succeeded, queue.items[0].status)
        assertEquals("content://saved/1", queue.items[0].outputUri)
        assertEquals(AiClipExportStatus.Failed, queue.items[1].status)
        assertTrue(queue.items[1].retryable)
        assertEquals(AiClipExportStatus.Failed, queue.items[2].status)
        assertTrue(queue.items[2].retryable)
        assertTrue(queue.items[2].message.orEmpty().contains("中断"))
        assertFalse(queue.active)
    }

    @Test
    fun backgroundSessionDeniesStartingClipBatch() = runTest {
        val session = ExportForegroundSession().apply { attachHost() }
        val h = build(foreground = session)
        val error = runCatching {
            h.coordinator.start(scope, "job", listOf(clip()), acceptWarning = false)
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error?.message.orEmpty().contains("前台"))
        assertTrue(h.exports.plans.isEmpty())
    }

    private fun kotlinx.coroutines.test.TestScope.pump() {
        repeat(10) { runCurrent() }
    }

    @Test
    fun prepareReportsAllowedWarningDeniedAndMissingSource() = runTest {
        val h = build()
        val c = clip()

        val allowed = h.coordinator.prepare(scope, "job", listOf(c))
        assertTrue(allowed.hasExportable)
        assertFalse(allowed.requiresWarning)
        assertTrue(allowed.clips.single().allowed)
        assertEquals(41_697L, allowed.clips.single().durationMs)
        assertEquals(ExportAudioTrack.Original, allowed.clips.single().audio)
        assertEquals(720, allowed.clips.single().outputWidth)
        assertEquals(1280, allowed.clips.single().outputHeight)

        h.authorizer.result = { _, _ -> AiClipAuthorizeResult.RequiresWarning("需要确认警告") }
        val warning = h.coordinator.prepare(scope, "job", listOf(c))
        assertTrue(warning.requiresWarning)
        assertEquals("需要确认警告", warning.warningMessage)
        assertTrue(warning.clips.single().allowed)

        h.authorizer.result = { _, _ -> AiClipAuthorizeResult.Denied("设备不支持该规格") }
        val denied = h.coordinator.prepare(scope, "job", listOf(c))
        assertFalse(denied.hasExportable)
        assertFalse(denied.clips.single().allowed)
        assertEquals("设备不支持该规格", denied.clips.single().message)
        assertEquals("设备不支持该规格", denied.blockedReason)

        h.assets.asset = null
        val missing = h.coordinator.prepare(scope, "job", listOf(c))
        assertFalse(missing.hasExportable)
        assertTrue(missing.clips.single().message.orEmpty().contains("原片不可用"))
    }

    @Test
    fun startExportsSeriallyAndRetriesOnlyFailedClipsWithoutReexportingSuccess() =
        runTest {
            val h = build()
            val first = clip("job:h1", "第一段")
            val second = clip("job:h2", "第二段")
            h.coordinator.start(scope, "job", listOf(first, second), acceptWarning = false)
            runCurrent()
            assertEquals(1, h.exports.plans.size)
            assertEquals("12min_第一段_00h05m24s-00h06m06s.mp4", h.exports.plans[0].outputName)
            assertFalse(h.exports.plans[0].fullProject)
            assertEquals(324_823_000L, h.exports.plans[0].clip.startUs)
            assertEquals(366_520_000L, h.exports.plans[0].clip.endUs)
            assertEquals(2_500, h.exports.plans[0].style.offsetMs)
            assertEquals(listOf(325_500L), h.exports.plans[0].timeline.map { it.timeMs })
            assertEquals(listOf(false), h.authorizer.calls.map { it.second })

            var queue = h.coordinator.state.value
            assertNotNull(queue)
            assertEquals(AiClipExportStatus.Running, queue!!.items[0].status)
            assertEquals("task-1", queue.items[0].exportTaskId)
            assertEquals(AiClipExportStatus.Pending, queue.items[1].status)

            h.exports.progress("task-1", 50)
            runCurrent()
            assertEquals(50, h.coordinator.state.value!!.items[0].progress)
            assertEquals(ExportStage.Encoding, h.coordinator.state.value!!.items[0].stage)

            h.exports.complete(ExportState.Saved("task-1", "content://media/1", "out1.mp4", null, ExportAudioTrack.Original))
            pump()
            queue = h.coordinator.state.value!!
            assertEquals(AiClipExportStatus.Succeeded, queue.items[0].status)
            assertEquals("content://media/1", queue.items[0].outputUri)
            assertEquals(2, h.exports.plans.size)
            assertEquals("12min_第二段_00h05m24s-00h06m06s.mp4", h.exports.plans[1].outputName)

            h.exports.complete(ExportState.Failed("task-2", "存储空间不足", ExportFailureKind.StorageFull))
            pump()
            queue = h.coordinator.state.value!!
            assertEquals(AiClipExportStatus.Failed, queue.items[1].status)
            assertTrue(queue.items[1].retryable)
            assertEquals("存储空间不足", queue.items[1].message)
            assertEquals(1, queue.succeededCount)
            assertEquals(1, queue.failedCount)
            assertFalse(queue.active)

            // 重试全部失败项：只重新提交第二段，已成功的第一段不重复导出。
            h.coordinator.retry(null)
            runCurrent()
            assertEquals(3, h.exports.plans.size)
            assertEquals("12min_第二段_00h05m24s-00h06m06s.mp4", h.exports.plans[2].outputName)
            queue = h.coordinator.state.value!!
            assertEquals(AiClipExportStatus.Succeeded, queue.items[0].status)
            assertEquals(AiClipExportStatus.Running, queue.items[1].status)

            h.exports.complete(ExportState.Saved("task-3", "content://media/2", "out2.mp4", null, ExportAudioTrack.Original))
            pump()
            queue = h.coordinator.state.value!!
            assertEquals(2, queue.succeededCount)
            assertEquals(0, queue.failedCount)
            assertEquals(100, queue.overallProgress)
        }

    @Test
    fun middleClipFailureDoesNotBlockThirdClipAndRetryOnlySubmitsFailedMiddleClip() =
        runTest {
            val h = build()
            val first = clip("job:h1", "第一段")
            val second = clip("job:h2", "第二段").let {
                it.copy(range = AiTimeRange(180_000, 220_000), original = AiTimeRange(180_000, 220_000))
            }
            val third = clip("job:h3", "第三段").let {
                it.copy(range = AiTimeRange(280_000, 300_000), original = AiTimeRange(280_000, 300_000))
            }
            h.coordinator.start(scope, "job", listOf(first, second, third), acceptWarning = false)
            runCurrent()
            assertEquals(1, h.exports.plans.size)
            assertEquals(AiClipExportStatus.Running, h.coordinator.state.value!!.items[0].status)
            assertEquals(AiClipExportStatus.Pending, h.coordinator.state.value!!.items[1].status)
            assertEquals(AiClipExportStatus.Pending, h.coordinator.state.value!!.items[2].status)

            h.exports.complete(ExportState.Saved("task-1", "content://media/1", "out1.mp4", null, ExportAudioTrack.Original))
            pump()
            var queue = h.coordinator.state.value!!
            assertEquals(AiClipExportStatus.Succeeded, queue.items[0].status)
            assertEquals(AiClipExportStatus.Running, queue.items[1].status)
            assertEquals(2, h.exports.plans.size)
            assertEquals(180_000_000L, h.exports.plans[1].clip.startUs)
            assertEquals(220_000_000L, h.exports.plans[1].clip.endUs)
            assertEquals("12min_第二段_00h03m00s-00h03m40s.mp4", h.exports.plans[1].outputName)

            // 第二个片段失败后，队列必须继续串行导出第三个片段。
            h.exports.complete(ExportState.Failed("task-2", "存储空间不足", ExportFailureKind.StorageFull))
            pump()
            queue = h.coordinator.state.value!!
            assertEquals(AiClipExportStatus.Succeeded, queue.items[0].status)
            assertEquals(AiClipExportStatus.Failed, queue.items[1].status)
            assertTrue(queue.items[1].retryable)
            assertEquals(AiClipExportStatus.Running, queue.items[2].status)
            assertEquals(3, h.exports.plans.size)
            assertEquals("12min_第三段_00h04m40s-00h05m00s.mp4", h.exports.plans[2].outputName)
            assertEquals(280_000_000L, h.exports.plans[2].clip.startUs)

            h.exports.complete(ExportState.Saved("task-3", "content://media/3", "out3.mp4", null, ExportAudioTrack.Original))
            pump()
            queue = h.coordinator.state.value!!
            assertEquals(2, queue.succeededCount)
            assertEquals(1, queue.failedCount)
            assertFalse(queue.active)
            val firstUri = queue.items[0].outputUri
            val thirdUri = queue.items[2].outputUri

            // 仅重试失败的第二个片段：已成功片段不重复提交、URI 保持不变。
            h.coordinator.retry(null)
            runCurrent()
            assertEquals(4, h.exports.plans.size)
            assertEquals("12min_第二段_00h03m00s-00h03m40s.mp4", h.exports.plans[3].outputName)
            assertEquals(180_000_000L, h.exports.plans[3].clip.startUs)
            queue = h.coordinator.state.value!!
            assertEquals(AiClipExportStatus.Succeeded, queue.items[0].status)
            assertEquals(firstUri, queue.items[0].outputUri)
            assertEquals(AiClipExportStatus.Running, queue.items[1].status)
            assertEquals(AiClipExportStatus.Succeeded, queue.items[2].status)
            assertEquals(thirdUri, queue.items[2].outputUri)

            h.exports.complete(ExportState.Saved("task-4", "content://media/2", "out2.mp4", null, ExportAudioTrack.Original))
            pump()
            queue = h.coordinator.state.value!!
            assertEquals(3, queue.succeededCount)
            assertEquals(0, queue.failedCount)
            assertEquals(100, queue.overallProgress)
        }

    @Test
    fun submitFailureMarksClipRetryableAndContinuesRemainingQueue() = runTest {
        val h = build()
        h.exports.submitError = SecurityException("没有权限保存到相册")
        h.coordinator.start(scope, "job", listOf(clip("job:h1", "第一段"), clip("job:h2", "第二段")), acceptWarning = false)
        pump()
        var queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Failed, queue.items[0].status)
        assertTrue(queue.items[0].retryable)
        assertEquals("没有权限保存到相册", queue.items[0].message)
        assertEquals(AiClipExportStatus.Running, queue.items[1].status)
        assertEquals(1, h.exports.plans.size)
        assertEquals("12min_第二段_00h05m24s-00h06m06s.mp4", h.exports.plans[0].outputName)

        h.exports.complete(ExportState.Saved("task-1", "content://media/2", "out2.mp4", null, ExportAudioTrack.Original))
        pump()
        queue = h.coordinator.state.value!!
        assertEquals(1, queue.succeededCount)
        assertEquals(1, queue.failedCount)

        h.coordinator.retry("job:h1")
        runCurrent()
        assertEquals(2, h.exports.plans.size)
        assertEquals("12min_第一段_00h05m24s-00h06m06s.mp4", h.exports.plans[1].outputName)
        assertEquals(AiClipExportStatus.Succeeded, h.coordinator.state.value!!.items[1].status)
        h.exports.complete(ExportState.Saved("task-2", "content://media/1", "out1.mp4", null, ExportAudioTrack.Original))
        pump()
        queue = h.coordinator.state.value!!
        assertEquals(2, queue.succeededCount)
        assertEquals(0, queue.failedCount)
    }

    @Test
    fun cancelStopsCurrentClipAndMarksRemainingCancelled() = runTest {
        val h = build()
        h.coordinator.start(scope, "job", listOf(clip("job:h1"), clip("job:h2")), acceptWarning = false)
        runCurrent()
        assertEquals(1, h.exports.plans.size)

        h.coordinator.cancel()
        runCurrent()
        assertEquals(listOf("task-1"), h.exports.cancelled)
        var queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Cancelled, queue.items[1].status)

        h.exports.complete(ExportState.Cancelled("task-1"))
        pump()
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Cancelled, queue.items[0].status)
        assertEquals(AiClipExportStatus.Cancelled, queue.items[1].status)
        assertEquals(1, h.exports.plans.size)
        assertFalse(queue.active)
    }

    @Test
    fun cancelBeforeSubmitDoesNotSubmitExportAndMarksCurrentAndPendingCancelled() = runTest {
        val h = build()
        val gate = CompletableDeferred<Unit>()
        h.authorizer.gate = gate
        h.coordinator.start(scope, "job", listOf(clip("job:h1"), clip("job:h2")), acceptWarning = false)
        runCurrent()
        var queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Running, queue.items[0].status)
        assertNull(queue.items[0].exportTaskId)
        assertEquals(0, h.exports.plans.size)

        h.coordinator.cancel()
        runCurrent()
        assertEquals(0, h.exports.plans.size)
        assertTrue(h.exports.cancelled.isEmpty())
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Cancelled, queue.items[1].status)

        gate.complete(Unit)
        pump()
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Cancelled, queue.items[0].status)
        assertEquals(AiClipExportStatus.Cancelled, queue.items[1].status)
        assertEquals(0, h.exports.plans.size)
        assertFalse(queue.active)
    }

    @Test
    fun cancelDuringSubmitWindowCancelsStartedTaskAndMarksCurrentClipCancelled() = runTest {
        val h = build()
        val submitGate = CompletableDeferred<Unit>()
        h.exports.submitGate = submitGate
        h.coordinator.start(scope, "job", listOf(clip("job:h1"), clip("job:h2")), acceptWarning = false)
        runCurrent()
        assertEquals(1, h.exports.plans.size)
        var queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Running, queue.items[0].status)
        assertNull(queue.items[0].exportTaskId)

        h.coordinator.cancel()
        runCurrent()
        assertTrue(h.exports.cancelled.isEmpty())
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Cancelled, queue.items[1].status)

        submitGate.complete(Unit)
        pump()
        assertEquals(listOf("task-1"), h.exports.cancelled)
        queue = h.coordinator.state.value!!
        assertEquals("task-1", queue.items[0].exportTaskId)

        h.exports.complete(ExportState.Cancelled("task-1"))
        pump()
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Cancelled, queue.items[0].status)
        assertEquals(AiClipExportStatus.Cancelled, queue.items[1].status)
        assertEquals(1, h.exports.plans.size)
        assertFalse(queue.active)
    }

    @Test
    fun warningWarningAcceptanceIssuesTokenAndUnacceptedWarningFailsRetryable() =
        runTest {
            val h = build()
            h.authorizer.result = { _, accepted ->
                if (accepted) AiClipAuthorizeResult.Allowed("token-1")
                else AiClipAuthorizeResult.RequiresWarning("请确认警告")
            }
            h.coordinator.start(scope, "job", listOf(clip()), acceptWarning = true)
            runCurrent()
            assertEquals("token-1", h.exports.plans.single().warningConfirmationToken)
            assertTrue(h.authorizer.calls.single().second)
            h.exports.complete(ExportState.Saved("task-1", "content://media/1", "out.mp4", null, ExportAudioTrack.Original))
            pump()
            assertEquals(AiClipExportStatus.Succeeded, h.coordinator.state.value!!.items.single().status)

            val h2 = build()
            h2.authorizer.result = { _, _ -> AiClipAuthorizeResult.RequiresWarning("请确认警告") }
            h2.coordinator.start(scope, "job", listOf(clip()), acceptWarning = false)
            pump()
            assertTrue(h2.exports.plans.isEmpty())
            val item = h2.coordinator.state.value!!.items.single()
            assertEquals(AiClipExportStatus.Failed, item.status)
            assertTrue(item.retryable)
            assertEquals("请确认警告", item.message)
        }

    @Test
    fun restoreReconcilesInterruptedClipsPersistsAndIsolatesAccounts() =
        runTest {
            val h = build()
            val done = AiClipExportItem(
                clip = clip("job:h1", "已完成段"),
                status = AiClipExportStatus.Succeeded,
                progress = 100,
                outputUri = "content://media/done",
                filename = "done.mp4",
                retryable = false,
                updatedAtMs = 1,
            )
            val interrupted = AiClipExportItem(
                clip = clip("job:h2", "中断段"),
                status = AiClipExportStatus.Running,
                exportTaskId = "old-task",
                updatedAtMs = 2,
            )
            val pending = AiClipExportItem(clip = clip("job:h3", "待导出段"), status = AiClipExportStatus.Pending, updatedAtMs = 3)
            h.store.put(scope, AiClipExportQueue(jobId = "job", items = listOf(done, interrupted, pending), updatedAtMs = 3))

            h.coordinator.restore(scope, "job")
            var queue = h.coordinator.state.value!!
            assertEquals(AiClipExportStatus.Succeeded, queue.items[0].status)
            assertEquals("content://media/done", queue.items[0].outputUri)
            assertEquals(AiClipExportStatus.Failed, queue.items[1].status)
            assertTrue(queue.items[1].retryable)
            assertEquals("上次导出被中断，可重试", queue.items[1].message)
            assertEquals(AiClipExportStatus.Pending, queue.items[2].status)
            // 对账结果已写回持久化存储。
            assertEquals(AiClipExportStatus.Failed, h.store.get(scope, "job")!!.items[1].status)

            // 账号隔离：其他账号看不到当前队列。
            h.coordinator.restore(otherScope, "job")
            assertNull(h.coordinator.state.value)
            h.coordinator.restore(scope, "job")
            assertNotNull(h.coordinator.state.value)
            assertEquals(AiClipExportStatus.Failed, h.coordinator.state.value!!.items[1].status)
            // 损坏记录 fail-closed 为可展示错误，不覆盖原文件。
            h.store.unreadable = true
            h.coordinator.restore(scope, "job-bad")
            assertNotNull(h.coordinator.state.value?.loadError)
        }

    @Test
    fun resumePendingAndRetryInterruptedOnlySubmitsUnfinishedClips() =
        runTest {
            val h = build()
            val succeeded = AiClipExportItem(
                clip = clip("job:h1", "已完成段"),
                status = AiClipExportStatus.Succeeded,
                outputUri = "content://media/done",
                filename = "done.mp4",
                retryable = false,
                updatedAtMs = 1,
            )
            val interrupted = AiClipExportItem(
                clip = clip("job:h2", "中断段"),
                status = AiClipExportStatus.Running,
                exportTaskId = "old-task",
                updatedAtMs = 2,
            )
            h.store.put(scope, AiClipExportQueue(jobId = "job", items = listOf(succeeded, interrupted), updatedAtMs = 2))
            h.coordinator.restore(scope, "job")
            h.coordinator.retry(null)
            runCurrent()
            assertEquals(1, h.exports.plans.size)
            assertEquals("12min_中断段_00h05m24s-00h06m06s.mp4", h.exports.plans.single().outputName)
            h.exports.complete(ExportState.Saved("task-1", "content://media/2", "out2.mp4", null, ExportAudioTrack.Original))
            pump()
            val queue = h.coordinator.state.value!!
            assertEquals(2, queue.succeededCount)
            assertEquals("content://media/done", queue.items[0].outputUri)
        }

    private fun failedQueue(message: String = "原失败") = AiClipExportQueue(
        jobId = "job",
        items = listOf(
            AiClipExportItem(
                clip = clip("job:h1", "失败段"),
                status = AiClipExportStatus.Failed,
                message = message,
                retryable = true,
                updatedAtMs = 1L,
            ),
        ),
        updatedAtMs = 1L,
    )

    private fun foregroundSession(
        resumed: Boolean = true,
        screenOn: Boolean = true,
        locked: Boolean = false,
    ) = ExportForegroundSession().apply {
        attachHost()
        if (resumed) onActivityResumed() else onActivityPaused()
        onScreenState(screenOn, locked)
    }

    @Test
    fun retryDeniedByBusyBackgroundAndLockKeepsFailedStateWithoutOrphanPending() = runTest {
        val session = foregroundSession()
        val h = build(foreground = session)
        h.store.put(scope, failedQueue())
        h.coordinator.restore(scope, "job")

        // 存在其他导出任务：拒绝重试，保留原失败状态且不占用新运行。
        val otherRun = (session.beginRun(com.pockt48.lrc_to_cc_video.data.export.ExportRunKind.ProjectBatch) as
            com.pockt48.lrc_to_cc_video.data.export.ExportRunStart.Started).runId
        val busyError = runCatching { h.coordinator.retry(null) }.exceptionOrNull()
        assertTrue(busyError is IllegalStateException)
        assertTrue(busyError?.message.orEmpty().isNotBlank())
        var queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Failed, queue.items.single().status)
        assertEquals("原失败", queue.items.single().message)
        assertFalse(queue.active)
        assertTrue(h.exports.plans.isEmpty())
        assertEquals(otherRun, session.currentRunId())
        session.finishRun(otherRun)

        // 应用在后台：拒绝重试。
        session.onActivityPaused()
        session.onActivityStopped(changingConfigurations = false)
        val backgroundError = runCatching { h.coordinator.retry(null) }.exceptionOrNull()
        assertTrue(backgroundError is IllegalStateException)
        assertTrue(backgroundError?.message.orEmpty().contains("前台"))
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Failed, queue.items.single().status)
        assertTrue(h.exports.plans.isEmpty())
        assertNull(session.currentRunId())

        // 锁屏：拒绝重试。
        session.onActivityResumed()
        session.onScreenState(screenInteractive = false, keyguardLocked = false)
        val lockedError = runCatching { h.coordinator.retry(null) }.exceptionOrNull()
        assertTrue(lockedError is IllegalStateException)
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Failed, queue.items.single().status)
        assertTrue(h.exports.plans.isEmpty())
        assertNull(session.currentRunId())

        // 恢复中景前台后再次重试成功，且不会自动执行之前被拒绝的请求。
        session.onScreenState(screenInteractive = true, keyguardLocked = false)
        session.onActivityResumed()
        assertNull(session.currentRunId())
        h.coordinator.retry(null)
        pump()
        assertEquals(1, h.exports.plans.size)
        val plan = h.exports.plans.single()
        assertTrue(plan.source is com.pockt48.lrc_to_cc_video.domain.model.ExportSource.AiClip)
        val source = plan.source as com.pockt48.lrc_to_cc_video.domain.model.ExportSource.AiClip
        assertEquals("job", source.jobId)
        assertEquals("job:h1", source.clipId)
        assertEquals(sha256Hex(scope.key()), source.scopeKeyHash)
        h.exports.complete(ExportState.Saved("task-1", "content://media/ok", "ok.mp4"))
        pump()
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Succeeded, queue.items.single().status)
        assertFalse(queue.active)
        assertNull(session.currentRunId())
    }

    @Test
    fun retryPersistenceFailureAndCancellationReleaseForegroundRun() = runTest {
        val session = foregroundSession()
        val h = build(foreground = session)
        h.store.put(scope, failedQueue())
        h.coordinator.restore(scope, "job")

        // 申请运行成功后模拟写盘失败：回滚、释放运行身份、保留失败状态。
        h.store.saveError = java.io.IOException("disk full")
        val saveError = runCatching { h.coordinator.retry(null) }.exceptionOrNull()
        assertTrue(saveError is java.io.IOException)
        var queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Failed, queue.items.single().status)
        assertEquals("原失败", queue.items.single().message)
        assertNull(session.currentRunId())
        assertTrue(h.exports.plans.isEmpty())
        assertEquals(AiClipExportStatus.Failed, h.store.get(scope, "job")?.items?.single()?.status)

        // 重试期间协程取消：释放运行身份，不落半完成 Pending。
        val gate = CompletableDeferred<Unit>()
        h.store.saveGate = gate
        val job = launch { h.coordinator.retry(null) }
        runCurrent()
        assertNotNull(session.currentRunId())
        job.cancel()
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Failed, queue.items.single().status)
        assertNull(session.currentRunId())
        assertTrue(h.exports.plans.isEmpty())
        assertEquals(AiClipExportStatus.Failed, h.store.get(scope, "job")?.items?.single()?.status)

        // 取消后再次重试可成功，不留永久 active 队列。
        h.coordinator.retry(null)
        pump()
        assertEquals(1, h.exports.plans.size)
        h.exports.complete(ExportState.Saved("task-1", "content://media/1", "1.mp4"))
        pump()
        queue = h.coordinator.state.value!!
        assertEquals(AiClipExportStatus.Succeeded, queue.items.single().status)
        assertFalse(queue.active)
        assertNull(session.currentRunId())
    }

    @Test
    fun rapidDoubleRetryCreatesSingleWorkerAndRejectedRetryDoesNotAutoRunAfterRestart() = runTest {
        val session = foregroundSession()
        val h = build(foreground = session)
        h.store.put(scope, failedQueue())
        h.coordinator.restore(scope, "job")

        val gate = CompletableDeferred<Unit>()
        h.store.saveGate = gate
        val first = launch { h.coordinator.retry(null) }
        val second = launch { h.coordinator.retry(null) }
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        pump()
        assertEquals(1, h.exports.plans.size)
        h.exports.complete(ExportState.Saved("task-1", "content://media/1", "1.mp4"))
        pump()
        assertEquals(1, h.exports.plans.size)
        assertEquals(AiClipExportStatus.Succeeded, h.coordinator.state.value!!.items.single().status)
        assertFalse(h.coordinator.state.value!!.active)
        first.cancel()
        second.cancel()

        // 模拟应用重启：之前被拒绝的重试不会自动执行。
        val restartSession = foregroundSession(resumed = false)
        val restarted = AiClipExportCoordinator(
            exports = h.exports,
            assets = h.assets,
            prepare = PrepareExportUseCase(),
            authorizer = h.authorizer,
            store = h.store,
            taskScope = backgroundScope,
            clock = { 9_000L },
            foreground = restartSession,
        )
        h.store.put(scope, failedQueue("被拒绝的原失败"))
        val rejected = runCatching {
            runTestRestartRejected(restartSession, h.store, restarted)
        }
        // 上面仅构造重启场景；先验证拒绝状态保持，再 restore 不会自动执行。
        assertTrue(rejected.isSuccess)
        val queue = restarted.state.value
        assertEquals(AiClipExportStatus.Failed, queue?.items?.single()?.status)
        assertEquals("被拒绝的原失败", queue?.items?.single()?.message)
        assertFalse(queue?.active ?: true)
    }

    private suspend fun runTestRestartRejected(
        session: ExportForegroundSession,
        store: MemoryQueueStore,
        coordinator: AiClipExportCoordinator,
    ) {
        coordinator.restore(scope, "job")
        // 应用在后台：重试被拒绝，队列保持失败。
        session.onActivityPaused()
        session.onActivityStopped(changingConfigurations = false)
        val denied = runCatching { coordinator.retry(null) }.exceptionOrNull()
        assertTrue(denied is IllegalStateException)
        assertEquals(AiClipExportStatus.Failed, coordinator.state.value?.items?.single()?.status)
        assertEquals("被拒绝的原失败", coordinator.state.value?.items?.single()?.message)
        assertFalse(coordinator.state.value?.active ?: true)
        assertEquals(AiClipExportStatus.Failed, store.get(scope, "job")?.items?.single()?.status)
    }
}
