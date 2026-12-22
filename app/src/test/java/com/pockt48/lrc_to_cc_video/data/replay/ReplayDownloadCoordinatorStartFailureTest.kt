package com.pockt48.lrc_to_cc_video.data.replay

import android.app.ForegroundServiceStartNotAllowedException
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.RemuxResult
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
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
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * P1-01 回归：前台服务启动失败后的状态机一致性。
 * 全部用例走真实 [ReplayDownloadCoordinator]，通过可注入 startService 回调制造失败，
 * 验证 activeId/hasWork、状态、Journal、分片与 manifest、后续提交及迟到的旧回调隔离。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReplayDownloadCoordinatorStartFailureTest {
    private lateinit var root: File
    private lateinit var journal: MemoryRecordStore
    private lateinit var workspace: TempWorkspace
    private lateinit var assets: FakeAssets
    private lateinit var coordinator: ReplayDownloadCoordinator

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        root = Files.createTempDirectory("replay-start-failure").toFile()
        journal = MemoryRecordStore()
        workspace = TempWorkspace(root)
        assets = FakeAssets()
        coordinator = newCoordinator()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        root.deleteRecursively()
    }

    private fun newCoordinator() = ReplayDownloadCoordinator(
        journal = journal,
        files = workspace,
        remuxer = UnusedRemuxer(),
        assets = assets,
        client = OkHttpClient(),
    )

    private fun source(liveId: String = "1001") = ReplayMediaSource(
        liveId = liveId,
        playlistUrl = "https://idol-vod.48.cn/vod/live/$liveId/index.m3u8",
        title = "启动失败回归",
        streamerName = "主播",
        startedAtMs = 0L,
    )

    private fun taskId(liveId: String = "1001") = coordinator.taskId(liveId)

    private fun assertReleasedAndFailed(id: String, expectedMessagePart: String? = null) {
        assertFalse("启动失败后不得继续占用 activeId", coordinator.hasWork(id))
        assertNull("启动失败后不得保留运行身份", coordinator.activeAttemptFor(id))
        val state = coordinator.state.value
        assertTrue("启动失败后必须落到明确终止态，实际：$state", state is ReplayDownloadState.Failed)
        state as ReplayDownloadState.Failed
        assertEquals(id, state.id)
        assertTrue("失败原因不得为空", state.message.isNotBlank())
        expectedMessagePart?.let { assertTrue("失败文案应包含 $it，实际：${state.message}", state.message.contains(it)) }
        val record = requireNotNull(journal.read())
        assertEquals(ReplayDownloadJournal.FAILED, record.status)
        assertTrue(record.message.isNotBlank())
    }

    @Test
    fun t01_submitStartFailureRollsBackToTerminalState(): Unit = runBlocking {
        val thrown = runCatching {
            coordinator.submit(source()) { throw IllegalStateException("background start denied by OEM") }
        }.exceptionOrNull()
        assertTrue("启动失败应向调用方抛出可读异常，实际：$thrown", thrown is ReplayDownloadException)
        assertReleasedAndFailed(taskId())
    }

    @Test
    fun t02_redownloadStartFailureRollsBackToTerminalState(): Unit = runBlocking {
        val thrown = runCatching {
            coordinator.redownload(source()) { throw IllegalStateException("redownload service failed") }
        }.exceptionOrNull()
        assertTrue(thrown is ReplayDownloadException)
        assertReleasedAndFailed(taskId())
    }

    @Test
    fun t03_foregroundServiceStartNotAllowedIsMappedToExplicitFailure(): Unit = runBlocking {
        val blocked = ForegroundServiceStartNotAllowedException("ForegroundServiceStartNotAllowedException")
        val thrown = runCatching {
            coordinator.submit(source()) { throw blocked }
        }.exceptionOrNull()
        assertTrue(thrown is ReplayDownloadException)
        assertReleasedAndFailed(taskId(), "前台")
    }

    @Test
    fun t04_securityExceptionIsMappedToExplicitFailure(): Unit = runBlocking {
        val thrown = runCatching {
            coordinator.submit(source()) { throw SecurityException("permission denied") }
        }.exceptionOrNull()
        assertTrue(thrown is ReplayDownloadException)
        assertReleasedAndFailed(taskId(), "权限")
    }

    @Test
    fun t05_startFailureNeverStaysWorking(): Unit = runBlocking {
        runCatching { coordinator.submit(source()) { throw IllegalStateException("boom") } }
        val state = coordinator.state.value
        assertTrue(state is ReplayDownloadState.Failed)
        assertFalse(state is ReplayDownloadState.Working)
        assertFalse(state is ReplayDownloadState.Interrupted)
        assertEquals(ReplayDownloadJournal.FAILED, journal.read()?.status)
        assertFalse(coordinator.hasWork(taskId()))
    }

    @Test
    fun t06_resubmitSameTaskAfterStartFailureSucceeds(): Unit = runBlocking {
        val src = source()
        var starts = 0
        runCatching {
            coordinator.submit(src) {
                starts++
                throw IllegalStateException("first start failed")
            }
        }
        assertReleasedAndFailed(taskId())
        assertEquals(1, starts)

        coordinator.submit(src) { starts++ }
        assertEquals("失败后同一任务应允许再次提交并重新启动服务", 2, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)
        assertTrue(coordinator.hasWork(taskId()))
        assertEquals(ReplayDownloadJournal.ACTIVE, journal.read()?.status)
        coordinator.complete(
            taskId(),
            ReplayDownloadState.Cancelled(taskId()),
            coordinator.activeAttemptFor(taskId()),
        )
        assertFalse(coordinator.hasWork(taskId()))
    }

    @Test
    fun t07_submitDifferentTaskAfterStartFailureSucceeds(): Unit = runBlocking {
        runCatching { coordinator.submit(source("1001")) { throw IllegalStateException("fail") } }
        assertReleasedAndFailed(taskId("1001"))

        var starts = 0
        coordinator.submit(source("2002")) { starts++ }
        assertEquals(1, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)
        assertTrue(coordinator.hasWork(taskId("2002")))
        assertEquals(taskId("2002"), journal.read()?.id)
        coordinator.complete(
            taskId("2002"),
            ReplayDownloadState.Cancelled(taskId("2002")),
            coordinator.activeAttemptFor(taskId("2002")),
        )
    }

    @Test
    fun t08_processRecreationRestoresExplicitFailureNotDownloading(): Unit = runBlocking {
        val src = source()
        val segments = workspace.segmentsDirectory(taskId()).apply { mkdirs() }
        File(segments, "000.ts").writeBytes(ByteArray(188 * 2).also { it[0] = 0x47 })
        journal.write(
            ReplayDownloadJournal.Record(
                id = taskId(),
                liveId = src.liveId,
                playlistUrl = src.playlistUrl,
                title = src.title,
                streamerName = src.streamerName,
                segmentCount = 1,
                completedSegments = 1,
                segmentManifest = "trusted-manifest",
                status = ReplayDownloadJournal.FAILED,
            ),
        )
        runCatching { coordinator.submit(src) { throw IllegalStateException("fail") } }
        assertReleasedAndFailed(taskId())

        // 模拟进程重建：同一快照与工作目录上的全新协调器。
        val rebuilt = newCoordinator()
        rebuilt.restore()
        val restored = rebuilt.state.value
        assertTrue("重启恢复不得回到 Working/Interrupted，实际：$restored", restored is ReplayDownloadState.Failed)
        assertFalse(rebuilt.hasWork(taskId()))
        assertEquals(ReplayDownloadJournal.FAILED, journal.read()?.status)
        assertTrue(File(segments, "000.ts").isFile)
    }

    @Test
    fun t09_validSegmentsAndManifestSurviveStartFailure(): Unit = runBlocking {
        val src = source()
        val segments = workspace.segmentsDirectory(taskId()).apply { mkdirs() }
        val segment = File(segments, "000.ts")
        val payload = ByteArray(188 * 3).also { bytes ->
            var offset = 0
            while (offset < bytes.size) {
                bytes[offset] = 0x47
                offset += 188
            }
        }
        segment.writeBytes(payload)
        val derivedJoined = workspace.joinedFile(taskId()).apply { parentFile?.mkdirs(); writeBytes(ByteArray(64)) }
        val derivedOutput = File(workspace.workDirectory(taskId()), "output.mp4.partial").apply {
            writeBytes(ByteArray(32))
        }
        journal.write(
            ReplayDownloadJournal.Record(
                id = taskId(),
                liveId = src.liveId,
                playlistUrl = src.playlistUrl,
                title = src.title,
                streamerName = src.streamerName,
                downloadedBytes = payload.size.toLong(),
                segmentCount = 1,
                completedSegments = 1,
                segmentManifest = "trusted-manifest-v1",
                status = ReplayDownloadJournal.FAILED,
            ),
        )

        runCatching { coordinator.submit(src) { throw IllegalStateException("start failed") } }
        assertReleasedAndFailed(taskId())

        assertTrue("有效分片必须保留", segment.isFile)
        assertEquals(payload.size, segment.length().toInt())
        val record = requireNotNull(journal.read())
        assertEquals("可信 manifest 必须保留", "trusted-manifest-v1", record.segmentManifest)
        assertEquals(1, record.segmentCount)
        assertEquals(1, record.completedSegments)
        assertEquals(payload.size.toLong(), record.downloadedBytes)
        assertFalse("本次失败产生的拼接派生物应清理", derivedJoined.exists())
        assertFalse("本次失败产生的封装中间产物应清理", derivedOutput.exists())
        assertEquals("不得误删素材库内容", 0, assets.removed.size)
    }

    @Test
    fun t10_startFailureConcurrentWithUserCancelEndsCancelledAndResubmittable(): Unit = runBlocking {
        val src = source()
        var starts = 0
        val thrown = runCatching {
            coordinator.submit(src) { id ->
                starts++
                coordinator.markCancelling(id)
                throw IllegalStateException("start failed after cancel")
            }
        }.exceptionOrNull()
        assertTrue(thrown is ReplayDownloadException)
        assertFalse(coordinator.hasWork(taskId()))
        assertNull(coordinator.activeAttemptFor(taskId()))
        assertTrue(coordinator.state.value is ReplayDownloadState.Cancelled)
        assertEquals(ReplayDownloadJournal.CANCELLED, journal.read()?.status)

        coordinator.submit(src) { starts++ }
        assertEquals("取消与启动失败竞态后仍可重新提交", 2, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)
        coordinator.complete(
            taskId(),
            ReplayDownloadState.Cancelled(taskId()),
            coordinator.activeAttemptFor(taskId()),
        )
    }

    @Test
    fun t11_staleStartFailureCannotPolluteNewAttempt(): Unit = runBlocking {
        val src = source()
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        var starts = 0
        val firstRun = Thread {
            runBlocking {
                runCatching {
                    coordinator.submit(src) {
                        starts++
                        firstEntered.countDown()
                        releaseFirst.await(5, TimeUnit.SECONDS)
                        throw IllegalStateException("late old attempt failure")
                    }
                }
            }
        }.apply { start() }
        assertTrue(firstEntered.await(5, TimeUnit.SECONDS))

        // 旧尝试的启动回调尚未返回时任务已终止，用户重新提交同一 liveId 形成新运行。
        coordinator.complete(
            taskId(),
            ReplayDownloadState.Cancelled(taskId()),
            coordinator.activeAttemptFor(taskId()),
        )
        coordinator.submit(src) { starts++ }
        assertEquals(2, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)
        assertEquals(ReplayDownloadJournal.ACTIVE, journal.read()?.status)
        val newAttempt = coordinator.activeAttemptFor(taskId())
        assertNotNull(newAttempt)

        releaseFirst.countDown()
        firstRun.join(5_000)

        val current = coordinator.state.value
        assertTrue("旧启动失败不得覆盖新运行，实际：$current", current is ReplayDownloadState.Working)
        assertTrue(coordinator.hasWork(taskId(), newAttempt))
        assertEquals(newAttempt, coordinator.activeAttemptFor(taskId()))
        assertEquals(ReplayDownloadJournal.ACTIVE, journal.read()?.status)
        coordinator.complete(taskId(), ReplayDownloadState.Cancelled(taskId()), newAttempt)
    }

    @Test
    fun t12_sameLiveIdConsecutiveRetriesKeepIndependentAttempts(): Unit = runBlocking {
        val src = source()
        var starts = 0
        repeat(2) { index ->
            val thrown = runCatching {
                coordinator.submit(src) {
                    starts++
                    throw IllegalStateException("retry $index failed")
                }
            }.exceptionOrNull()
            assertTrue(thrown is ReplayDownloadException)
            assertReleasedAndFailed(taskId())
            assertEquals(index + 1, starts)
        }
        coordinator.submit(src) { starts++ }
        assertEquals(3, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)
        assertTrue(coordinator.hasWork(taskId()))
        coordinator.complete(
            taskId(),
            ReplayDownloadState.Cancelled(taskId()),
            coordinator.activeAttemptFor(taskId()),
        )
    }

    @Test
    fun t13_completedTaskCannotBeOverwrittenByLateStartFailure(): Unit = runBlocking {
        val src = source()
        val firstEntered = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val worker = Thread {
            runBlocking {
                runCatching {
                    coordinator.submit(src) {
                        firstEntered.countDown()
                        releaseFirst.await(5, TimeUnit.SECONDS)
                        throw IllegalStateException("late failure after completion")
                    }
                }
            }
        }.apply { start() }
        assertTrue(firstEntered.await(5, TimeUnit.SECONDS))

        coordinator.complete(
            taskId(),
            ReplayDownloadState.Saved(taskId(), "asset-1", "完成.mp4", 1_024L),
            coordinator.activeAttemptFor(taskId()),
        )
        assertTrue(coordinator.state.value is ReplayDownloadState.Saved)
        assertEquals(ReplayDownloadJournal.SAVED, journal.read()?.status)

        releaseFirst.countDown()
        worker.join(5_000)

        val current = coordinator.state.value
        assertTrue("已完成任务不得被迟到的启动异常改写，实际：$current", current is ReplayDownloadState.Saved)
        assertEquals(ReplayDownloadJournal.SAVED, journal.read()?.status)
        assertEquals("asset-1", journal.read()?.assetId)
        assertFalse(coordinator.hasWork(taskId()))
    }

    @Test
    fun t14_serviceSideStartForegroundFailureEndsFailedWithoutStuckWorking(): Unit = runBlocking {
        val src = source()
        var starts = 0
        coordinator.submit(src) { id ->
            starts++
            // 模拟服务已收到请求但 startForeground 失败：服务通过 complete 回执失败终态。
            runBlocking {
                coordinator.complete(
                    id,
                    ReplayDownloadState.Failed(id, "无法启动后台下载：通知权限受限"),
                    coordinator.activeAttemptFor(id),
                )
            }
        }
        assertEquals(1, starts)
        assertReleasedAndFailed(taskId(), "无法启动后台下载")

        coordinator.submit(src) { starts++ }
        assertEquals("服务侧启动失败后允许重新提交", 2, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)
        coordinator.complete(
            taskId(),
            ReplayDownloadState.Cancelled(taskId()),
            coordinator.activeAttemptFor(taskId()),
        )
    }

    @Test
    fun t15_normalStartAndDuplicateSubmitMergeRegression(): Unit = runBlocking {
        val src = source()
        var starts = 0
        coordinator.submit(src) { starts++ }
        assertEquals(1, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)
        assertTrue(coordinator.hasWork(taskId()))
        assertNotNull(coordinator.activeAttemptFor(taskId()))
        assertEquals(ReplayDownloadJournal.ACTIVE, journal.read()?.status)

        // 同一回放在途重复提交：合并复用已有任务，不重复启动服务。
        coordinator.submit(src) { starts++ }
        assertEquals(1, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Working)

        // 另一任务在途时被明确拒绝。
        val rejected = runCatching { coordinator.submit(source("2002")) { starts++ } }.exceptionOrNull()
        assertTrue(rejected is ReplayDownloadException)
        assertEquals(1, starts)

        val attempt = coordinator.activeAttemptFor(taskId())
        coordinator.complete(taskId(), ReplayDownloadState.Saved(taskId(), "asset-1", "完成.mp4", 1_024L), attempt)
        assertTrue(coordinator.state.value is ReplayDownloadState.Saved)
        assertEquals(ReplayDownloadJournal.SAVED, journal.read()?.status)
        assertFalse(coordinator.hasWork(taskId()))

        // 已完成且素材有效：再次提交直接复用，不重新启动下载。
        assets.register("asset-1", "replay:1001")
        coordinator.submit(src) { starts++ }
        assertEquals(1, starts)
        assertTrue(coordinator.state.value is ReplayDownloadState.Saved)
    }

    private class MemoryRecordStore : ReplayDownloadRecordStore {
        var current: ReplayDownloadJournal.Record? = null
        override fun read(): ReplayDownloadJournal.Record? = current
        override fun write(record: ReplayDownloadJournal.Record) {
            current = record
        }
        override fun clear() {
            current = null
        }
    }

    private class TempWorkspace(root: File) : ReplayDownloadWorkspace {
        private val workspaceRoot = File(root, "replay-downloads").apply { mkdirs() }

        override fun workDirectory(taskId: String): File = File(workspaceRoot, taskId)
        override fun segmentsDirectory(taskId: String): File = File(workDirectory(taskId), "segments")
        override fun joinedFile(taskId: String): File = File(workDirectory(taskId), "joined.ts")
        override fun outputFile(taskId: String): File = File(workDirectory(taskId), "output.mp4")
        override suspend fun ensureSpaceForJoin(segmentsBytes: Long) = Unit
        override suspend fun ensureMinimumFreeSpace() = Unit
        override suspend fun join(taskId: String, segments: List<File>): File {
            val target = joinedFile(taskId)
            target.parentFile?.mkdirs()
            target.outputStream().use { output -> segments.forEach { output.write(it.readBytes()) } }
            return target
        }
        override fun inspectSegments(
            taskId: String,
            expectedSegmentCount: Int?,
            proofs: Map<Int, ReplaySegmentProof>,
        ): ReplayDownloadFiles.SegmentInspection =
            ReplaySegmentInspector.inspect(segmentsDirectory(taskId), expectedSegmentCount, proofs)
        override fun deleteTask(taskId: String) {
            workDirectory(taskId).deleteRecursively()
        }
        override fun pruneExcept(keepTaskId: String?) {
            workspaceRoot.listFiles()?.forEach { entry ->
                if (keepTaskId == null || entry.name != keepTaskId) entry.deleteRecursively()
            }
        }
        override fun deleteDerived(taskId: String) {
            val dir = workDirectory(taskId)
            listOf(
                joinedFile(taskId),
                File(dir, "${joinedFile(taskId).name}.partial"),
                outputFile(taskId),
                File(dir, "${outputFile(taskId).name}.partial"),
            ).forEach { file -> if (file.exists()) file.delete() }
        }
    }

    private class UnusedRemuxer : ReplayRemuxer {
        override val engineName: String = "unused"
        override suspend fun remux(
            source: File,
            target: File,
            onProgress: (RemuxProgress) -> Unit,
        ): RemuxResult = error("启动失败测试不应进入 remux")
    }

    private class FakeAssets : VideoAssets {
        val removed = mutableListOf<String>()
        private val assets = mutableMapOf<String, VideoAsset>()

        fun register(id: String, sourceId: String) {
            assets[id] = VideoAsset(
                id = id,
                fingerprint = "fp-$id",
                access = VideoAssetAccess.File("/tmp/$id.mp4"),
                metadata = VideoMetadata(
                    displayName = "$id.mp4",
                    durationUs = 1_000_000L,
                    rotationDegrees = 0,
                    displayWidth = 1280,
                    displayHeight = 720,
                    frameRate = 30f,
                    containerMime = "video/mp4",
                    videoMime = "video/avc",
                    audioMime = "audio/mp4a-latm",
                    hasAudio = true,
                    sizeBytes = 1_024L,
                    hdr = false,
                    seekable = true,
                    modifiedMs = 0L,
                ),
                sourceId = sourceId,
            )
        }

        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("未启用")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("未启用")
        override suspend fun verify(id: String): VideoAsset? = assets[id]
        override suspend fun findReusableBySourceId(sourceId: String): VideoAsset? =
            assets.values.lastOrNull { it.sourceId == sourceId }
        override suspend fun remove(id: String) {
            removed += id
        }
        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset = error("未启用")
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String): VideoLease? = null
    }
}
