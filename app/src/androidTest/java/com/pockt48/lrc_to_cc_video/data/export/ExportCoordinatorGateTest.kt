package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.data.settings.ExportEngineSwitch
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 有效规格无需设备记录，仍须保证参数、素材、并发回滚和成片校验。 */
@RunWith(AndroidJUnit4::class)
class ExportCoordinatorGateTest {

    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private class Fixture(
        val coordinator: ExportCoordinator,
        val journal: ExportJournal,
        val assets: CountingAssets,
        val directory: File,
        val context: Context,
    ) {
        var startedService: String? = null
    }

    private fun fixture(
        useHookedJournal: Boolean = false,
        artifactVerifier: ExportArtifactVerifier = ExportArtifactVerifier(FfmpegEngine()),
        legacyEngine: LegacyExportEngine = LegacyExportEngine(),
    ): Fixture {
        val directory = File(target.cacheDir, "gate-test-${UUID.randomUUID()}")
        directory.mkdirs()
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = File(directory, "no-backup").apply { mkdirs() }
            override fun getCacheDir() = File(directory, "cache").apply { mkdirs() }
            override fun getFilesDir() = File(directory, "files").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        val journal: ExportJournal = if (useHookedJournal) HookedJournal(context) else ExportJournal(context)
        val assets = CountingAssets()
        val exportCoordinator = ExportCoordinator(
            context = context,
            journal = journal,
            gallery = GalleryPublisher(context),
            works = MediaStoreVideos(context),
            images = BackgroundImageFiles(context),
            engines = ExportEngineSwitch(context),
            legacyEngine = legacyEngine,
            media3Engine = Media3ExportEngine(context),
            assets = assets,
            artifactVerifier = artifactVerifier,
        )
        return Fixture(
            exportCoordinator, journal, assets, directory, context,
        )
    }

    private fun withFixture(
        useHookedJournal: Boolean = false,
        artifactVerifier: ExportArtifactVerifier = ExportArtifactVerifier(FfmpegEngine()),
        legacyEngine: LegacyExportEngine = LegacyExportEngine(),
        block: (Fixture) -> Unit,
    ) {
        val f = fixture(useHookedJournal, artifactVerifier, legacyEngine)
        try {
            block(f)
        } finally {
            f.directory.deleteRecursively()
        }
    }

    @Test
    fun batchRequestKeepsTaskIdAndCleansUpItsOwnBackgroundSnapshot() = withFixture { f ->
        val images = BackgroundImageFiles(f.context)
        val original = BackgroundImage("project-${UUID.randomUUID()}", 16, 16)
        val file = images.path(original)
        file.parentFile!!.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        val taskId = "ue100b-${UUID.randomUUID()}"
        val base = plan()
        val request = base.copy(
            requestId = taskId,
            style = base.style.copy(customBackground = CustomBackground(original)),
        )
        runBlocking {
            f.coordinator.submit(request) { f.startedService = it }
            assertEquals(taskId, f.startedService)
            assertEquals(taskId, f.journal.read()?.id)
            val snapshot = file.parentFile!!.listFiles()!!.single { it.name.startsWith("task-") }
            assertTrue(file.readBytes().contentEquals(snapshot.readBytes()))
            f.coordinator.complete(taskId, ExportState.Cancelled(taskId))
            assertFalse(snapshot.exists())
            assertTrue(file.exists())
        }
    }

    @Test
    fun validPresetsSubmitWithoutDeviceVerification() {
        for (fps in listOf(24, 25, 30, 50, 60)) {
            withFixture { f ->
                val request = plan(fps).copy(style = VideoStyle(size = VideoSize.LANDSCAPE_LARGE))
                runBlocking {
                    f.coordinator.submit(request) { f.startedService = it }
                    val id = checkNotNull(f.startedService)
                    assertEquals(id, f.journal.read()?.id)
                    f.coordinator.complete(id, ExportState.Cancelled(id))
                }
            }
        }
    }

    @Test
    fun unauthorizedProjectFrameRateRejectsBeforeEnvironmentCollection() = withFixture { f ->
        val plan = ExportPlan(
            timeline = listOf(Comment(300, "观众", "内容")),
            style = VideoStyle(size = VideoSize.MEDIUM),
            clip = ExportClip(0, 6_000_000, true, 30),
            frameRateAuthorized = false,
        )
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        }

        assertTrue(error.message.orEmpty().contains("帧率"))
        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertEquals(0, f.assets.leaseCalls)
        assertNoArtifacts(f)
    }

    @Test
    fun illegalFrameRateOutsideFrozenPresetsRejectedAtExecutionLayer() = withFixture { f ->
        for (fps in listOf(20, 29, 120)) {
            val plan = ExportPlan(
                timeline = listOf(Comment(300, "观众", "内容")),
                style = VideoStyle(size = VideoSize.MEDIUM),
                clip = ExportClip(0, 6_000_000, true, fps),
            )
            val error = assertThrows("$fps fps 必须在执行层被拒绝", IllegalStateException::class.java) {
                runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
            }

            assertTrue(error.message.orEmpty().contains("输出帧率无效"))
            assertNull(f.startedService)
            assertNull(f.journal.read())
            assertEquals(0, f.assets.leaseCalls)
            assertFalse(f.coordinator.state.value is ExportState.Working)
            assertNoArtifacts(f)
        }
    }

    @Test
    fun compositionRequiresAnAccessibleAssetEvenWithoutDeviceVerification() = withFixture { f ->
        val failure = runCatching {
            runBlocking { f.coordinator.submit(compositionPlan()) { f.startedService = it } }
        }
        assertTrue(failure.isFailure)
        assertNull(f.startedService)
        assertEquals(1, f.assets.leaseCalls)
        assertNoArtifacts(f)
    }

    @Test
    fun cancellingWhileWaitingForExportLockReleasesAcquiredLease() = withFixture(
        useHookedJournal = true,
    ) { f ->
        val composition = compositionPlan()
        f.assets.leaseAsset = composition.video
        val journal = f.journal as HookedJournal

        // 先接受一个纯弹幕任务；随后用其 complete 写终态日志时占住导出锁。
        runBlocking { f.coordinator.submit(plan()) { f.startedService = it } }
        val firstId = checkNotNull(f.startedService)
        f.startedService = null

        val completeEntered = java.util.concurrent.CompletableFuture<Unit>()
        val releaseComplete = java.util.concurrent.CompletableFuture<Unit>()
        journal.onBeforeWrite = {
            completeEntered.complete(Unit)
            releaseComplete.join()
        }
        val secondLeaseAcquired = java.util.concurrent.CompletableFuture<Unit>()
        f.assets.onLease = { index ->
            if (index == 1) secondLeaseAcquired.complete(Unit)
        }

        runBlocking {
            val completing = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).async {
                f.coordinator.complete(firstId, ExportState.Cancelled(firstId))
            }
            completeEntered.join()
            val second = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).async {
                runCatching { f.coordinator.submit(composition) { f.startedService = it } }
            }
            secondLeaseAcquired.join()
            Thread.sleep(50)
            second.cancelAndJoin()

            org.junit.Assert.assertNull("被取消的第二提交不得启动服务", f.startedService)
            assertEquals("等待导出锁期间取消必须归还已获取的素材租约", 1, f.assets.releaseCalls)

            releaseComplete.complete(Unit)
            completing.await()
        }
    }

    @Test
    fun failedRollbackDoesNotDeleteConcurrentTaskJournalWithoutPrevious() = withFixture(
        useHookedJournal = true,
    ) { f ->
        val journal = f.journal as HookedJournal
        val planA = compositionPlan("项目A")
        val planB = compositionPlan("项目B")
        f.assets.leaseAsset = planA.video
        val rollbackEntered = java.util.concurrent.CompletableFuture<Unit>()
        val releaseRollback = java.util.concurrent.CompletableFuture<Unit>()
        var observedBeforeBWrite: String? = "unset"
        val submission = Job()
        journal.onAfterWrite = { submission.cancel() }
        journal.beforeClear = {
            rollbackEntered.complete(Unit)
            releaseRollback.join()
        }
        journal.beforeWrite = { ordinal ->
            if (ordinal == 2) observedBeforeBWrite = journal.read()?.id
        }
        val bLeaseAcquired = java.util.concurrent.CompletableFuture<Unit>()
        f.assets.onLease = { index ->
            if (index == 2) bLeaseAcquired.complete(Unit)
        }
        val services = java.util.concurrent.CopyOnWriteArrayList<String>()

        runBlocking {
            val a = CoroutineScope(Dispatchers.Default).async {
                runCatching {
                    kotlinx.coroutines.withContext(submission) {
                        f.coordinator.submit(planA) { services += "A:$it" }
                    }
                }
            }
            rollbackEntered.join()
            val b = CoroutineScope(Dispatchers.Default).async {
                f.coordinator.submit(planB) { services += "B:$it" }
            }
            bLeaseAcquired.join()
            Thread.sleep(50)
            assertTrue("A 未完成回滚前不得启动任何服务", services.isEmpty())
            assertEquals(2, f.assets.leaseCalls)
            assertEquals("A 尚未完成清理时其租约不应释放", 0, f.assets.releaseCalls)

            releaseRollback.complete(Unit)
            val aOutcome = a.await()
            assertTrue("A 必须因取消而回滚", aOutcome.exceptionOrNull() is kotlinx.coroutines.CancellationException)
            b.await()

            val serviceB = services.single()
            assertTrue(serviceB.startsWith("B:"))
            val idB = serviceB.removePrefix("B:")
            val record = checkNotNull(journal.read())
            assertEquals("B 的 Journal ID 必须保持正确", idB, record.id)
            assertEquals("项目B", record.folder)
            assertEquals("active", record.status)
            assertNull("A 回滚清除后 B 才写入 Journal", observedBeforeBWrite)
            assertEquals("A 的资源必须已释放", 1, f.assets.releaseCalls)
            f.coordinator.complete(idB, ExportState.Cancelled(idB))
            assertEquals(2, f.assets.releaseCalls)
        }
    }

    @Test
    fun failedRollbackRestoresPreviousJournalWithoutOverwritingConcurrentTask() = withFixture(
        useHookedJournal = true,
    ) { f ->
        val journal = f.journal as HookedJournal
        journal.write(
            ExportJournal.Record(
                id = "old-record",
                status = "saved",
                uri = "content://old",
                outputName = "old.mp4",
            ),
        )
        journal.resetCounts()
        val planA = compositionPlan("项目A")
        val planB = compositionPlan("项目B")
        f.assets.leaseAsset = planA.video
        val rollbackEntered = java.util.concurrent.CompletableFuture<Unit>()
        val releaseRollback = java.util.concurrent.CompletableFuture<Unit>()
        var observedBeforeBWrite: String? = null
        val submission = Job()
        journal.onAfterWrite = { submission.cancel() }
        journal.beforeWrite = { ordinal ->
            when (ordinal) {
                2 -> {
                    rollbackEntered.complete(Unit)
                    releaseRollback.join()
                }
                3 -> observedBeforeBWrite = journal.read()?.id
            }
        }
        val bLeaseAcquired = java.util.concurrent.CompletableFuture<Unit>()
        f.assets.onLease = { index ->
            if (index == 2) bLeaseAcquired.complete(Unit)
        }
        val services = java.util.concurrent.CopyOnWriteArrayList<String>()

        runBlocking {
            val a = CoroutineScope(Dispatchers.Default).async {
                runCatching {
                    kotlinx.coroutines.withContext(submission) {
                        f.coordinator.submit(planA) { services += "A:$it" }
                    }
                }
            }
            rollbackEntered.join()
            val b = CoroutineScope(Dispatchers.Default).async {
                f.coordinator.submit(planB) { services += "B:$it" }
            }
            bLeaseAcquired.join()
            Thread.sleep(50)
            assertTrue(services.isEmpty())

            releaseRollback.complete(Unit)
            val aOutcome = a.await()
            assertTrue(aOutcome.exceptionOrNull() is kotlinx.coroutines.CancellationException)
            b.await()

            val serviceB = services.single()
            assertTrue(serviceB.startsWith("B:"))
            val idB = serviceB.removePrefix("B:")
            val record = checkNotNull(journal.read())
            assertEquals("B 的 Journal ID 必须保持正确", idB, record.id)
            assertEquals("项目B", record.folder)
            assertEquals("active", record.status)
            assertEquals("A 回滚必须恢复旧 Journal 而不是覆盖 B", "old-record", observedBeforeBWrite)
            assertEquals("A 的资源必须已释放", 1, f.assets.releaseCalls)
            f.coordinator.complete(idB, ExportState.Cancelled(idB))
            assertEquals(2, f.assets.releaseCalls)
        }
    }

    @Test
    fun cancellingDuringLeaseAcquisitionReleasesOwnershipOnceReturned() = withFixture { f ->
        val plan = compositionPlan()
        f.assets.leaseAsset = plan.video
        val leaseEntered = java.util.concurrent.CompletableFuture<Unit>()
        val releaseLease = java.util.concurrent.CompletableFuture<Unit>()
        f.assets.onLease = { _ ->
            leaseEntered.complete(Unit)
            releaseLease.join()
        }
        var started: String? = null

        runBlocking {
            val job = CoroutineScope(Dispatchers.Default).launch {
                runCatching { f.coordinator.submit(plan) { started = it } }
            }
            leaseEntered.join()
            job.cancel()
            Thread.sleep(50)
            releaseLease.complete(Unit)
            job.join()
        }

        assertNull("取消后不得启动服务", started)
        assertEquals("IO 返回后租约必须被接手释放", 1, f.assets.leaseCalls)
        assertEquals(1, f.assets.releaseCalls)
        assertNull(f.journal.read())
        assertFalse(f.coordinator.state.value is ExportState.Working)
        assertNoArtifacts(f)
    }

    @Test
    fun artifactVerificationFailureDoesNotPublishOrLeaveTemporaryFile() = withFixture(
        artifactVerifier = FailingArtifactVerifier(),
    ) { f ->
        runBlocking { ExportEngineSwitch(f.context).write(ExportEngineKind.Legacy) }
        val plan = plan().copy(clip = ExportClip(0, 1_000_000, true, 30))
        runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        val id = checkNotNull(f.startedService)
        val name = checkNotNull(f.journal.read()?.outputName)
        val failure = runBlocking {
            runCatching { f.coordinator.encodeAndPublish(id, Job()) {} }.exceptionOrNull()
        }
        assertTrue("应因产物验证失败：${failure?.message}", failure?.message.orEmpty().contains("产物验证失败"))
        assertNotEquals("验证失败不得写入成功日志", "saved", f.journal.read()?.status)
        assertEquals("验证失败不得记录已发布字节数", 0L, f.journal.read()?.bytes)
        assertFalse("验证失败必须清理临时文件", File(f.directory, "cache/comments-$id.mp4").exists())
        assertEquals("验证失败不得写入相册", 0, publishedCount(f.context, name))
        assertFalse(f.coordinator.state.value is ExportState.Saved)
        runBlocking { f.coordinator.complete(id, ExportState.Failed(id, "产物验证失败")) }
        assertEquals("终态应为失败而非成功", "failed", f.journal.read()?.status)
        assertEquals("终态仍不得写入相册", 0, publishedCount(f.context, name))
    }

    @Test
    fun invalidEncoderOutputDoesNotPublishOrLeaveTemporaryFile() = withFixture(
        legacyEngine = MismatchedCaptureLegacyEngine(),
    ) { f ->
        runBlocking { ExportEngineSwitch(f.context).write(ExportEngineKind.Legacy) }
        val plan = plan().copy(clip = ExportClip(0, 1_000_000, true, 30))
        runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        val id = checkNotNull(f.startedService)
        val name = checkNotNull(f.journal.read()?.outputName)
        val failure = runBlocking {
            runCatching { f.coordinator.encodeAndPublish(id, Job()) {} }.exceptionOrNull()
        }
        assertTrue("应因产物验证失败：${failure?.message}", failure?.message.orEmpty().contains("产物验证失败"))
        assertNotEquals("产物验证失败不得写入成功日志", "saved", f.journal.read()?.status)
        assertEquals("产物验证失败不得记录已发布字节数", 0L, f.journal.read()?.bytes)
        assertFalse("产物验证失败必须清理临时文件", File(f.directory, "cache/comments-$id.mp4").exists())
        assertEquals("产物验证失败不得写入相册", 0, publishedCount(f.context, name))
        assertFalse(f.coordinator.state.value is ExportState.Saved)
        runBlocking { f.coordinator.complete(id, ExportState.Failed(id, "产物验证失败")) }
        assertEquals("failed", f.journal.read()?.status)
        assertEquals(0, publishedCount(f.context, name))
    }

    @Test
    fun legacyExportsWithoutDeviceRecordAndPublishesAfterArtifactVerification() = withFixture { f ->
        runBlocking { ExportEngineSwitch(f.context).write(ExportEngineKind.Legacy) }
        val plan = plan().copy(clip = ExportClip(0, 1_000_000, true, 30))
        runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        val id = checkNotNull(f.startedService)
        val result = runBlocking { f.coordinator.encodeAndPublish(id, Job()) {} }
        assertTrue("Legacy 应通过核验并保存：$result", result is ExportState.Saved)
        runBlocking { f.coordinator.complete(id, result) }
        val saved = result as ExportState.Saved
        try {
            assertEquals("saved", f.journal.read()?.status)
            assertEquals(ExportEngineKind.Legacy, f.journal.read()?.engine)
            assertTrue("已发布文件应可读取", f.context.contentResolver.openInputStream(Uri.parse(saved.uri)) != null)
            assertFalse("发布后临时文件必须清理", File(f.directory, "cache/comments-$id.mp4").exists())
        } finally {
            f.context.contentResolver.delete(Uri.parse(saved.uri), null, null)
        }
    }

    private fun publishedCount(context: Context, name: String): Int =
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Video.Media._ID),
            "${MediaStore.Video.Media.DISPLAY_NAME} = ?",
            arrayOf(name),
            null,
        )?.use { it.count } ?: 0

    private class FailingArtifactVerifier : ExportArtifactVerifier(FfmpegEngine()) {
        override suspend fun verify(
            file: File,
            plan: ExportPlan,
            spec: OutputSpec,
            decodeTimeoutMs: Long?,
            onActivity: () -> Unit,
        ): ExportArtifactVerifier.Result = ExportArtifactVerifier.Result(
            containerPassed = false,
            decodePassed = false,
            failures = listOf("forced-artifact-failure"),
            returnCode = 0,
            decodeErrorLogs = emptyList(),
        )
    }

    private class MismatchedCaptureLegacyEngine : LegacyExportEngine() {
        override suspend fun encode(
            file: File,
            plan: ExportPlan,
            images: BackgroundImageFiles?,
            encoderControl: ExportEncoderControl,
            onProgress: (Int) -> Unit,
        ): ExportEncoderCapture {
            file.writeBytes(ByteArray(32))
            return ExportEncoderCapture(
                taskId = encoderControl.taskId,
                requestedCodecName = encoderControl.expectedCodecName,
                capturedVideoCodecName = "different.actual.codec",
                capturedAudioCodecName = null,
                captureSource = "mismatch-fixture",
            )
        }
    }

    private fun assertNoArtifacts(f: Fixture) {
        assertFalse(
            "门禁拒绝不得产生临时输出/背景复制文件",
            f.directory.walkTopDown().any { it.isFile && !it.name.endsWith(".pb") },
        )
    }

    private fun plan(fps: Int = 30): ExportPlan = ExportPlan(
        timeline = listOf(Comment(300, "观众", "内容")),
        style = VideoStyle(size = VideoSize.MEDIUM),
        clip = ExportClip(0, 6_000_000, true, fps),
    )

    private fun compositionPlan(outputFolder: String = OutputPreferences.DefaultFolder): ExportPlan {
        val asset = videoAsset()
        return ExportPlan(
            timeline = listOf(Comment(300, "观众", "内容")),
            style = VideoStyle(size = VideoSize.MEDIUM),
            clip = ExportClip(0, 6_000_000, true, 30),
            video = asset,
            mode = ExportMode.Composition,
            outputFolder = outputFolder,
        )
    }

    private fun videoAsset() = VideoAsset(
        id = "video-1",
        fingerprint = "f".repeat(32),
        access = VideoAssetAccess.File("/tmp/video-1.mp4"),
        metadata = VideoMetadata(
            displayName = "video-1.mp4",
            durationUs = 10_000_000,
            rotationDegrees = 0,
            displayWidth = 1280,
            displayHeight = 720,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = null,
            hasAudio = false,
            sizeBytes = 1_024,
            hdr = false,
            seekable = true,
            modifiedMs = 0,
        ),
    )

    private class HookedJournal(context: Context) : ExportJournal(context) {
        var onBeforeWrite: (() -> Unit)? = null
        var onAfterWrite: (() -> Unit)? = null
        var beforeWrite: ((Int) -> Unit)? = null
        var beforeClear: (() -> Unit)? = null
        private var writeOrdinal = 0

        fun resetCounts() {
            writeOrdinal = 0
        }

        override fun write(record: Record) {
            val ordinal = ++writeOrdinal
            onBeforeWrite?.invoke()
            beforeWrite?.invoke(ordinal)
            super.write(record)
            val hook = onAfterWrite
            onAfterWrite = null
            hook?.invoke()
        }

        override fun clear() {
            beforeClear?.invoke()
            super.clear()
        }
    }

    private class CountingAssets : VideoAssets {
        var leaseCalls = 0
        var releaseCalls = 0
        var released = false
        var leaseAsset: VideoAsset? = null
        var onLease: (suspend (Int) -> Unit)? = null

        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset = error("unused")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("unused")

        override suspend fun verify(id: String): VideoAsset? = null
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset = error("unused")
        override suspend fun lease(id: String): VideoLease? {
            leaseCalls++
            onLease?.invoke(leaseCalls)
            val asset = leaseAsset ?: return null
            return VideoLease(asset) {
                releaseCalls++
                released = true
            }
        }
    }

}
