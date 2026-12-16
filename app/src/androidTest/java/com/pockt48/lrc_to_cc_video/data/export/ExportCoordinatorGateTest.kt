package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.capability.BuiltinVerifiedRegistrySource
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.settings.ExportEngineSwitch
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B-02-C：ExportCoordinator 实际执行前独立能力/策略校验。
 * 门禁拒绝时必须发生在日志写入、素材租约、任务创建与前台服务启动之前。
 */
@RunWith(AndroidJUnit4::class)
class ExportCoordinatorGateTest {

    private val target = InstrumentationRegistry.getInstrumentation().targetContext

    private class Fixture(
        val coordinator: ExportCoordinator,
        val journal: ExportJournal,
        val assets: CountingAssets,
        val collector: FakeCollector,
        val directory: File,
    ) {
        var startedService: String? = null
    }

    private fun fixture(
        declaration: CapabilityQueryResult,
        environment: EnvironmentResolution = ready,
    ): Fixture {
        val directory = File(target.cacheDir, "gate-test-${UUID.randomUUID()}")
        directory.mkdirs()
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = File(directory, "no-backup").apply { mkdirs() }
            override fun getCacheDir() = File(directory, "cache").apply { mkdirs() }
            override fun getFilesDir() = File(directory, "files").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        val journal = ExportJournal(context)
        val assets = CountingAssets()
        val collector = FakeCollector(DeviceEnvironmentCollection(device, environment))
        val coordinator = CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = BuiltinVerifiedRegistrySource.builtIn(),
            tracker = RequestGenerationTracker(),
        )
        val exportCoordinator = ExportCoordinator(
            context = context,
            journal = journal,
            gallery = GalleryPublisher(context),
            works = MediaStoreVideos(context),
            images = BackgroundImageFiles(context),
            engines = ExportEngineSwitch(context),
            legacyEngine = LegacyExportEngine(),
            media3Engine = Media3ExportEngine(context),
            assets = assets,
            environmentCollector = collector,
            declarationQuery = FakeDeclaration(declaration),
            capabilityCoordinator = coordinator,
        )
        return Fixture(exportCoordinator, journal, assets, collector, directory)
    }

    private fun withFixture(
        declaration: CapabilityQueryResult,
        environment: EnvironmentResolution = ready,
        block: (Fixture) -> Unit,
    ) {
        val fixture = fixture(declaration, environment)
        try {
            block(fixture)
        } finally {
            fixture.directory.deleteRecursively()
        }
    }

    @Test
    fun unsupportedDeclarationRejectsBeforeJournalLeaseOrServiceStart() = withFixture(
        declaration = CapabilityQueryResult.Unsupported,
        environment = EnvironmentResolution.Pending,
    ) { f ->
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(compositionPlan(), { f.startedService = it }) }
        }

        assertEquals("设备明确不支持当前规格", error.message)
        assertNull("门禁拒绝不得启动前台服务", f.startedService)
        assertFalse(f.coordinator.state.value is ExportState.Working)
        assertNull("门禁拒绝不得写入导出日志", f.journal.read())
        assertEquals("门禁拒绝不得申请素材租约", 0, f.assets.leaseCalls)
        assertFalse("门禁拒绝不得产生临时输出", f.directory.walkTopDown().any { it.name.startsWith("comments-") })
    }

    @Test
    fun fpsGateRejectsEvenWhenDeclarationSupported() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
    ) { f ->
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(plan(fps = 24), { f.startedService = it }) }
        }

        assertEquals("当前帧率需通过设备验证后才能导出", error.message)
        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertEquals(0, f.assets.leaseCalls)
        assertFalse(f.coordinator.state.value is ExportState.Working)
    }

    @Test
    fun standardPresetWithoutVerifiedRecordRejects() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
    ) { f ->
        val plan = ExportPlan(
            timeline = listOf(Comment(300, "观众", "内容")),
            style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM),
            clip = ExportClip(0, 6_000_000, true, 30),
        )
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        }

        assertEquals("当前规格暂不可导出", error.message)
        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertFalse(f.coordinator.state.value is ExportState.Working)
    }

    @Test
    fun unauthorizedProjectFrameRateRejectsBeforeEnvironmentCollection() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
    ) { f ->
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
        assertEquals("非法帧率授权应在能力采集前拒绝", 0, f.collector.calls)
        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertEquals(0, f.assets.leaseCalls)
    }

    private fun plan(fps: Int = 30): ExportPlan = ExportPlan(
        timeline = listOf(Comment(300, "观众", "内容")),
        style = VideoStyle(size = VideoSize.MEDIUM),
        clip = ExportClip(0, 6_000_000, true, fps),
    )

    private fun compositionPlan(): ExportPlan {
        val asset = VideoAsset(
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
        return ExportPlan(
            timeline = listOf(Comment(300, "观众", "内容")),
            style = VideoStyle(size = VideoSize.MEDIUM),
            clip = ExportClip(0, 6_000_000, true, 30),
            video = asset,
            mode = ExportMode.Composition,
        )
    }

    private class FakeCollector(var next: DeviceEnvironmentCollection) : DeviceEnvironmentCollector {
        var calls = 0
        override suspend fun collect(): DeviceEnvironmentCollection {
            calls++
            return next
        }
    }

    private class FakeDeclaration(private val result: CapabilityQueryResult) : DeclarationCapabilityQuery {
        override suspend fun query(spec: OutputSpec): CapabilityQueryResult = result
    }

    private class CountingAssets : VideoAssets {
        var leaseCalls = 0
        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset = error("unused")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit): VideoAsset =
            error("unused")

        override suspend fun verify(id: String): VideoAsset? = null
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun adopt(file: File, displayName: String, sourceId: String): VideoAsset = error("unused")
        override suspend fun lease(id: String): VideoLease? {
            leaseCalls++
            return null
        }
    }

    private companion object {
        val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
        val encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
        val ready = EnvironmentResolution.Ready(
            DeviceEnvironmentFingerprint(
                buildFingerprint = "fingerprint",
                avcEncoders = listOf(encoder),
                media3Version = "1.11.1",
                pipelineVersion = 1,
            ),
        )
    }
}
