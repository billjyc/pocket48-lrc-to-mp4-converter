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
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.policy.ExportAuthorization
import com.pockt48.lrc_to_cc_video.domain.policy.ExportAuthorizationEvaluator
import com.pockt48.lrc_to_cc_video.domain.policy.ExportExecutionBinding
import com.pockt48.lrc_to_cc_video.domain.policy.ExportWarningAuthority
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B-02-C：ExportCoordinator 实际执行前独立能力/策略/警告确认校验。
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
        val declaration: FakeDeclaration,
        val registrySource: MutableRegistrySource,
        val warningAuthority: ExportWarningAuthority,
        val capabilityCoordinator: CapabilityQueryCoordinator,
        val directory: File,
        val context: Context,
    ) {
        var startedService: String? = null
    }

    private fun fixture(
        declaration: CapabilityQueryResult,
        environment: EnvironmentResolution = ready,
        registry: VerifiedOutputRegistry = emptyRegistry(),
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
        val warningAuthority = ExportWarningAuthority()
        val collector = FakeCollector(DeviceEnvironmentCollection(device, environment))
        val declarationFake = FakeDeclaration(declaration)
        val registrySource = MutableRegistrySource(registry)
        val coordinator = CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = registrySource,
            tracker = RequestGenerationTracker(),
        )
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
            environmentCollector = collector,
            declarationQuery = declarationFake,
            capabilityCoordinator = coordinator,
            warningAuthority = warningAuthority,
            artifactVerifier = artifactVerifier,
        )
        return Fixture(
            exportCoordinator, journal, assets, collector, declarationFake, registrySource,
            warningAuthority, coordinator, directory, context,
        )
    }

    private fun withFixture(
        declaration: CapabilityQueryResult,
        environment: EnvironmentResolution = ready,
        registry: VerifiedOutputRegistry = emptyRegistry(),
        useHookedJournal: Boolean = false,
        artifactVerifier: ExportArtifactVerifier = ExportArtifactVerifier(FfmpegEngine()),
        legacyEngine: LegacyExportEngine = LegacyExportEngine(),
        block: (Fixture) -> Unit,
    ) {
        val f = fixture(declaration, environment, registry, useHookedJournal, artifactVerifier, legacyEngine)
        try {
            block(f)
        } finally {
            f.directory.deleteRecursively()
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
        assertNoArtifacts(f)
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
        assertNoArtifacts(f)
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
        assertNoArtifacts(f)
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
        assertNoArtifacts(f)
    }

    @Test
    fun illegalFrameRateOutsideFrozenPresetsRejectedAtExecutionLayer() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
    ) { f ->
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
            assertEquals("执行层应先拒绝非法帧率，不触发能力采集", 0, f.collector.calls)
            assertNull(f.startedService)
            assertNull(f.journal.read())
            assertEquals(0, f.assets.leaseCalls)
            assertFalse(f.coordinator.state.value is ExportState.Working)
            assertNoArtifacts(f)
        }
    }

    @Test
    fun allowWithWarningWithoutValidConfirmationRejectedBeforeSideEffects() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
    ) { f ->
        val plan = plan()
        val missing = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        }
        assertEquals("当前规格需要确认导出警告，请重新确认后再导出", missing.message)

        val forged = plan.copy(warningConfirmationToken = "warning-confirm-1")
        val forgedError = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(forged) { f.startedService = it } }
        }
        assertEquals("当前规格需要确认导出警告，请重新确认后再导出", forgedError.message)

        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertEquals(0, f.assets.leaseCalls)
        assertFalse(f.coordinator.state.value is ExportState.Working)
        assertNoArtifacts(f)
    }

    @Test
    fun validWarningConfirmationAllowsExecutionAndIsSingleUse() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
    ) { f ->
        val base = plan()
        val evaluator = ExportAuthorizationEvaluator(
            f.capabilityCoordinator, f.collector, f.declaration, scope = Any(),
        )
        val authorized = runBlocking { evaluator.authorize(customSpec, ExportMode.PureDanmu) }
        assertTrue(authorized is ExportAuthorization.Authorized)
        authorized as ExportAuthorization.Authorized
        assertTrue(authorized.warningRequired)
        val token = f.warningAuthority.issue(ExportExecutionBinding.of(base, authorized.authorizationContext))
        val confirmed = base.copy(warningConfirmationToken = token)

        runBlocking { f.coordinator.submit(confirmed) { f.startedService = it } }
        val id = assertNotNull(f.startedService).let { f.startedService!! }
        assertTrue(f.coordinator.state.value is ExportState.Working)
        assertNotNull(f.journal.read())
        assertEquals(1, runBlocking { f.journal.read()?.let { 1 } ?: 0 })

        runBlocking { f.coordinator.complete(id, ExportState.Cancelled(id)) }
        f.startedService = null
        val reused = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(confirmed) { f.startedService = it } }
        }
        assertEquals("当前规格需要确认导出警告，请重新确认后再导出", reused.message)
        assertNull("已消费确认令牌不得再次启动服务", f.startedService)
    }

    @Test
    fun allowBecomingAllowWithWarningBeforeExecutionRejectsUnconfirmedPlan() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistry(customSpec, ExportMode.PureDanmu),
    ) { f ->
        val plan = plan()
        val evaluator = ExportAuthorizationEvaluator(
            f.capabilityCoordinator, f.collector, f.declaration, scope = Any(),
        )
        val first = runBlocking { evaluator.authorize(customSpec, ExportMode.PureDanmu) }
        assertTrue(first is ExportAuthorization.Authorized)
        assertFalse((first as ExportAuthorization.Authorized).warningRequired)

        // 执行前 Registry 变化使 Allow 变为 AllowWithWarning；旧计划无确认令牌，不得无确认执行。
        f.registrySource.currentSnapshot = emptyRegistry()
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        }
        assertEquals("当前规格需要确认导出警告，请重新确认后再导出", error.message)
        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertNoArtifacts(f)
    }

    @Test
    fun confirmationInvalidAfterEnvironmentChange() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
    ) { f ->
        val base = plan()
        val evaluator = ExportAuthorizationEvaluator(
            f.capabilityCoordinator, f.collector, f.declaration, scope = Any(),
        )
        val authorized = runBlocking { evaluator.authorize(customSpec, ExportMode.PureDanmu) }
        authorized as ExportAuthorization.Authorized
        val token = f.warningAuthority.issue(ExportExecutionBinding.of(base, authorized.authorizationContext))

        f.collector.next = DeviceEnvironmentCollection(
            device,
            EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint("changed-env", listOf(encoder), "1.11.1", 1),
            ),
        )
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(base.copy(warningConfirmationToken = token)) { f.startedService = it } }
        }
        assertEquals("当前规格需要确认导出警告，请重新确认后再导出", error.message)
        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertNoArtifacts(f)
    }

    @Test
    fun confirmationInvalidAfterRegistryVersionChange() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
    ) { f ->
        val base = plan()
        val evaluator = ExportAuthorizationEvaluator(
            f.capabilityCoordinator, f.collector, f.declaration, scope = Any(),
        )
        val authorized = runBlocking { evaluator.authorize(customSpec, ExportMode.PureDanmu) }
        authorized as ExportAuthorization.Authorized
        val token = f.warningAuthority.issue(ExportExecutionBinding.of(base, authorized.authorizationContext))

        f.registrySource.currentSnapshot = emptyRegistry(schemaVersion = 2)
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(base.copy(warningConfirmationToken = token)) { f.startedService = it } }
        }
        assertEquals("当前规格需要确认导出警告，请重新确认后再导出", error.message)
        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertNoArtifacts(f)
    }

    @Test
    fun tokenInvalidBeforeAcceptanceReleasesLeaseAndDoesNotStartService() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistry(customSpec, ExportMode.Composition),
    ) { f ->
        val plan = compositionPlan()
        f.assets.leaseAsset = plan.video
        f.assets.onLease = { _ -> f.capabilityCoordinator.invalidateEnvironment() }

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        }

        assertEquals("设备能力策略已过期，请重试", error.message)
        assertEquals(1, f.assets.leaseCalls)
        assertTrue("接受前失效必须归还素材租约", f.assets.released)
        assertNull(f.startedService)
        assertNull(f.journal.read())
        assertFalse(f.coordinator.state.value is ExportState.Working)
        assertNoArtifacts(f)
    }

    @Test
    fun consumedWarningTokenDuringJournalWriteRejectsAndRollsBackJournal() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        useHookedJournal = true,
    ) { f ->
        val base = plan()
        val evaluator = ExportAuthorizationEvaluator(
            f.capabilityCoordinator, f.collector, f.declaration, scope = Any(),
        )
        val authorized = runBlocking { evaluator.authorize(customSpec, ExportMode.PureDanmu) }
        authorized as ExportAuthorization.Authorized
        val binding = ExportExecutionBinding.of(base, authorized.authorizationContext)
        val token = f.warningAuthority.issue(binding)
        // 校验之后、接受之前的挂起窗口内令牌被其他提交消费。
        (f.journal as HookedJournal).onAfterWrite = {
            assertTrue(f.warningAuthority.consume(token, binding))
        }

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(base.copy(warningConfirmationToken = token)) { f.startedService = it } }
        }

        assertEquals("警告确认已失效，请重新确认后再导出", error.message)
        assertNull(f.startedService)
        assertNull("失败时必须回滚已写入的导出日志", f.journal.read())
        assertFalse(f.coordinator.state.value is ExportState.Working)
        assertEquals(0, f.warningAuthority.activeCount)
        assertNoArtifacts(f)
    }

    @Test
    fun capabilityInvalidatedDuringJournalWriteRejectsRollsBackAndReleasesLease() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistry(customSpec, ExportMode.Composition),
        useHookedJournal = true,
    ) { f ->
        val plan = compositionPlan()
        f.assets.leaseAsset = plan.video
        (f.journal as HookedJournal).onAfterWrite = {
            runBlocking { f.capabilityCoordinator.invalidateEnvironment() }
        }

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        }

        assertEquals("设备能力策略已过期，请重试", error.message)
        assertNull(f.startedService)
        assertNull("校验窗口失效时必须回滚导出日志", f.journal.read())
        assertEquals(1, f.assets.leaseCalls)
        assertEquals("校验窗口失效时必须归还素材租约", 1, f.assets.releaseCalls)
        assertFalse(f.coordinator.state.value is ExportState.Working)
        assertNoArtifacts(f)
    }

    @Test
    fun cancellingWhileWaitingForExportLockReleasesAcquiredLease() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistryFor(
            customSpec to ExportMode.PureDanmu,
            customSpec to ExportMode.Composition,
        ),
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
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistryFor(customSpec to ExportMode.Composition),
        useHookedJournal = true,
    ) { f ->
        val journal = f.journal as HookedJournal
        val planA = compositionPlan("项目A")
        val planB = compositionPlan("项目B")
        f.assets.leaseAsset = planA.video
        val rollbackEntered = java.util.concurrent.CompletableFuture<Unit>()
        val releaseRollback = java.util.concurrent.CompletableFuture<Unit>()
        var observedBeforeBWrite: String? = "unset"
        journal.onAfterWrite = { runBlocking { f.capabilityCoordinator.invalidateEnvironment() } }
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
                runCatching { f.coordinator.submit(planA) { services += "A:$it" } }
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
            assertTrue("A 必须因授权失效失败", aOutcome.exceptionOrNull() is IllegalStateException)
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
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistryFor(customSpec to ExportMode.Composition),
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
        journal.onAfterWrite = { runBlocking { f.capabilityCoordinator.invalidateEnvironment() } }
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
                runCatching { f.coordinator.submit(planA) { services += "A:$it" } }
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
            assertTrue(aOutcome.exceptionOrNull() is IllegalStateException)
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
    fun cancellingDuringLeaseAcquisitionReleasesOwnershipOnceReturned() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistry(customSpec, ExportMode.Composition),
    ) { f ->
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
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        artifactVerifier = FailingArtifactVerifier(),
    ) { f ->
        runBlocking { ExportEngineSwitch(f.context).write(ExportEngineKind.Legacy) }
        val plan = plan().copy(clip = ExportClip(0, 1_000_000, true, 30))
        runBlocking { f.coordinator.submit(confirmedPlan(f, plan)) { f.startedService = it } }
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
    fun encoderIdentityMismatchDoesNotPublishOrLeaveTemporaryFile() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistry(customSpec, ExportMode.PureDanmu),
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
        assertTrue("应因编码器身份核验失败：${failure?.message}", failure?.message.orEmpty().contains("编码器身份验证失败"))
        assertNotEquals("编码器核验失败不得写入成功日志", "saved", f.journal.read()?.status)
        assertEquals("编码器核验失败不得记录已发布字节数", 0L, f.journal.read()?.bytes)
        assertFalse("编码器核验失败必须清理临时文件", File(f.directory, "cache/comments-$id.mp4").exists())
        assertEquals("编码器核验失败不得写入相册", 0, publishedCount(f.context, name))
        assertFalse(f.coordinator.state.value is ExportState.Saved)
        runBlocking { f.coordinator.complete(id, ExportState.Failed(id, "编码器身份验证失败")) }
        assertEquals("failed", f.journal.read()?.status)
        assertEquals(0, publishedCount(f.context, name))
    }

    @Test
    fun legacyPathAExportsWithMatchingVerifiedEncoderAndPublishesAfterVerification() = withFixture(
        declaration = CapabilityQueryResult.Supported(listOf(encoder)),
        registry = verifiedRegistry(customSpec, ExportMode.PureDanmu),
    ) { f ->
        val hasFixtureEncoder = scanAvcSurfaceEncoders().encoders.any { it.info.name == encoder.codecName }
        assumeTrue("设备不存在夹具编码器 ${encoder.codecName}", hasFixtureEncoder)
        runBlocking { ExportEngineSwitch(f.context).write(ExportEngineKind.Legacy) }
        val plan = plan().copy(clip = ExportClip(0, 1_000_000, true, 30))
        runBlocking { f.coordinator.submit(plan) { f.startedService = it } }
        val id = checkNotNull(f.startedService)
        val result = runBlocking { f.coordinator.encodeAndPublish(id, Job()) {} }
        assertTrue("路径 A Legacy 应通过核验并保存：$result", result is ExportState.Saved)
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

    private suspend fun confirmedPlan(f: Fixture, plan: ExportPlan): ExportPlan {
        val spec = OutputSpec(plan.style.size.width, plan.style.size.height, plan.frameRateFps)
        val evaluator = ExportAuthorizationEvaluator(f.capabilityCoordinator, f.collector, f.declaration, scope = Any())
        val authorized = evaluator.authorize(spec, plan.mode) as ExportAuthorization.Authorized
        return if (authorized.warningRequired) {
            val binding = ExportExecutionBinding.of(plan, authorized.authorizationContext)
            plan.copy(warningConfirmationToken = f.warningAuthority.issue(binding))
        } else {
            plan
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

    private class MutableRegistrySource(override var currentSnapshot: VerifiedOutputRegistry) : RegistryVersionSource

    private class FakeCollector(var next: DeviceEnvironmentCollection) : DeviceEnvironmentCollector {
        var calls = 0
        override suspend fun collect(): DeviceEnvironmentCollection {
            calls++
            return next
        }
    }

    private class FakeDeclaration(var result: CapabilityQueryResult) : DeclarationCapabilityQuery {
        override suspend fun query(spec: OutputSpec): CapabilityQueryResult = result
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

    private companion object {
        val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
        val encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
        val fingerprint = DeviceEnvironmentFingerprint(
            buildFingerprint = "fingerprint",
            avcEncoders = listOf(encoder),
            media3Version = "1.11.1",
            pipelineVersion = 1,
        )
        val ready = EnvironmentResolution.Ready(fingerprint)
        val customSpec = OutputSpec(1280, 480, 30)

        fun emptyRegistry(schemaVersion: Int = 1): VerifiedOutputRegistry {
            val result = VerifiedOutputRegistry.build(schemaVersion, emptyList())
            check(result is RegistryBuildResult.Success) { "fixture build failed: $result" }
            return result.registry
        }

        fun verifiedRegistry(spec: OutputSpec, mode: ExportMode): VerifiedOutputRegistry =
            verifiedRegistryFor(spec to mode)

        fun verifiedRegistryFor(vararg entries: Pair<OutputSpec, ExportMode>): VerifiedOutputRegistry {
            val records = entries.mapIndexed { index, (spec, mode) ->
                VerifiedOutputRecord(
                    device = device,
                    environment = fingerprint,
                    encoder = encoder,
                    spec = spec,
                    mode = mode,
                    evidenceRef = "gate-fixture-${index + 1}",
                    verifiedAtUtc = "2026-12-15T00:00:00Z",
                )
            }
            val result = VerifiedOutputRegistry.build(1, records)
            check(result is RegistryBuildResult.Success) { "fixture build failed: $result" }
            return result.registry
        }
    }
}
