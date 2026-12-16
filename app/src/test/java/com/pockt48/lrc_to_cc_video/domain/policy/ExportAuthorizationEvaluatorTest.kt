package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 导出前独立校验：全部策略组合、非 Ready 环境、令牌过期、环境/Registry 变化。 */
@OptIn(ExperimentalCoroutinesApi::class)
class ExportAuthorizationEvaluatorTest {

    private val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    private val encoderA = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val encoderB = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)
    private val fingerprint = DeviceEnvironmentFingerprint(
        buildFingerprint = "fingerprint",
        avcEncoders = listOf(encoderA, encoderB),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )
    private val ready = EnvironmentResolution.Ready(fingerprint)
    private val readyCollection = DeviceEnvironmentCollection(device, ready)
    private val spec = OutputSpec(1280, 720, 30)
    private val customSpec = OutputSpec(1280, 480, 30)

    private fun registry(vararg records: VerifiedOutputRecord): VerifiedOutputRegistry {
        val result = VerifiedOutputRegistry.build(1, records.toList())
        check(result is RegistryBuildResult.Success) { "fixture registry build failed: $result" }
        return result.registry
    }

    private fun record(
        spec: OutputSpec,
        encoder: EncoderIdentity = encoderA,
        mode: ExportMode = ExportMode.Composition,
        evidence: String = "evidence-1",
    ) = VerifiedOutputRecord(
        device = device,
        environment = fingerprint,
        encoder = encoder,
        spec = spec,
        mode = mode,
        evidenceRef = evidence,
        verifiedAtUtc = "2026-12-15T00:00:00Z",
    )

    private fun coordinator(registry: VerifiedOutputRegistry = registry()) =
        CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = FixedRegistrySource(registry),
            tracker = RequestGenerationTracker(),
        )

    private fun evaluator(
        coordinator: CapabilityQueryCoordinator,
        collector: DeviceEnvironmentCollector = FakeCollector(readyCollection),
        declaration: FakeDeclaration = FakeDeclaration(CapabilityQueryResult.Supported(listOf(encoderA))),
    ) = ExportAuthorizationEvaluator(coordinator, collector, declaration, scope = Any())

    @Test
    fun illegalFrameRateIsRejectedBeforeEnvironmentCollection() = runTest {
        val collector = FakeCollector(readyCollection)
        val gate = evaluator(coordinator(), collector)
        for (fps in listOf(0, -1, 20, 29, 120)) {
            val outcome = gate.authorize(OutputSpec(1280, 480, fps), ExportMode.Composition)
            assertTrue("$fps fps 应被拒绝", outcome is ExportAuthorization.Denied)
            assertEquals("输出帧率无效，请重新选择帧率后再导出", (outcome as ExportAuthorization.Denied).message)
        }
        assertEquals(0, collector.calls)
    }

    @Test
    fun epochChangeDuringCollectDiscardsStaleEnvironmentAndDenies() = runTest {
        // 旧环境存在匹配 VERIFIED 记录；若误用旧快照会得到 Allow。
        val coordinator = coordinator(registry(record(spec)))
        var collectCalls = 0
        val collector = object : DeviceEnvironmentCollector {
            override suspend fun collect(): DeviceEnvironmentCollection {
                collectCalls++
                // 采集期间其他消费者触发全局失效，但本次采集仍返回失效前环境。
                coordinator.invalidateEnvironment()
                return readyCollection
            }
        }

        val outcome = evaluator(coordinator, collector).authorize(spec, ExportMode.Composition)

        assertTrue("失效期间采集的旧环境不得签出 Authorized", outcome is ExportAuthorization.Denied)
        assertEquals("设备能力策略已过期，请重试", (outcome as ExportAuthorization.Denied).message)
        assertEquals(1, collectCalls)
    }

    @Test
    fun matchedVerifiedRecordAllowsWithoutWarning() = runTest {
        val registry = registry(record(spec))
        val outcome = evaluator(coordinator(registry)).authorize(spec, ExportMode.Composition)

        assertTrue(outcome is ExportAuthorization.Authorized)
        outcome as ExportAuthorization.Authorized
        assertFalse(outcome.warningRequired)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Allow), outcome.resolution.policy)
    }

    @Test
    fun supportedCustomWithoutMatchAllowsWithWarning() = runTest {
        val outcome = evaluator(coordinator()).authorize(customSpec, ExportMode.Composition)

        assertTrue(outcome is ExportAuthorization.Authorized)
        outcome as ExportAuthorization.Authorized
        assertTrue(outcome.warningRequired)
        assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning), outcome.resolution.policy)
    }

    @Test
    fun queryFailedWithoutMatchAllowsWithWarningForStandardAndCustom() = runTest {
        val declaration = FakeDeclaration(CapabilityQueryResult.QueryFailed)
        for (target in listOf(spec, customSpec)) {
            val outcome = evaluator(coordinator(), declaration = declaration).authorize(target, ExportMode.Composition)
            assertTrue(outcome is ExportAuthorization.Authorized)
            outcome as ExportAuthorization.Authorized
            assertTrue(outcome.warningRequired)
            assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning), outcome.resolution.policy)
        }
    }

    @Test
    fun unsupportedPrecedesEnvironmentStatesAndDeniesExecution() = runTest {
        val declaration = FakeDeclaration(CapabilityQueryResult.Unsupported)
        for (environment in listOf(
            ready,
            EnvironmentResolution.Pending,
            EnvironmentResolution.Incomplete,
        )) {
            val collector = FakeCollector(DeviceEnvironmentCollection(device, environment))
            val outcome = evaluator(coordinator(), collector, declaration).authorize(spec, ExportMode.Composition)
            assertTrue("$environment 应拒绝", outcome is ExportAuthorization.Denied)
            assertEquals("设备明确不支持当前规格", (outcome as ExportAuthorization.Denied).message)
        }
    }

    @Test
    fun fpsGateRequiresMatchedVerifiedRecordEvenForCustomSpec() = runTest {
        for (fps in listOf(24, 25)) {
            val target = OutputSpec(1280, 480, fps)
            val denied = evaluator(coordinator()).authorize(target, ExportMode.Composition)
            assertTrue("$fps fps 无匹配应拒绝", denied is ExportAuthorization.Denied)
            assertEquals("当前帧率需通过设备验证后才能导出", (denied as ExportAuthorization.Denied).message)

            val allowed = evaluator(coordinator(registry(record(target)))).authorize(target, ExportMode.Composition)
            assertTrue("$fps fps 已匹配应通过", allowed is ExportAuthorization.Authorized)
            allowed as ExportAuthorization.Authorized
            assertFalse(allowed.warningRequired)
            assertEquals(ExportPolicyResolution.Resolved(ExportPolicy.Allow), allowed.resolution.policy)
        }
    }

    @Test
    fun pendingDecisionAndAmbiguousMatchesDenyExecution() = runTest {
        val failedMatched = evaluator(
            coordinator(registry(record(spec))),
            declaration = FakeDeclaration(CapabilityQueryResult.QueryFailed),
        ).authorize(spec, ExportMode.Composition)
        assertTrue(failedMatched is ExportAuthorization.Denied)
        assertEquals("当前规格等待人工确认，暂不可导出", (failedMatched as ExportAuthorization.Denied).message)

        val ambiguous = evaluator(
            coordinator(registry(record(spec, encoderA, evidence = "e1"), record(spec, encoderB, evidence = "e2"))),
            declaration = FakeDeclaration(CapabilityQueryResult.Supported(listOf(encoderA, encoderB))),
        ).authorize(spec, ExportMode.Composition)
        assertTrue(ambiguous is ExportAuthorization.Denied)
        assertEquals("当前规格等待人工确认，暂不可导出", (ambiguous as ExportAuthorization.Denied).message)
    }

    @Test
    fun nonReadyEnvironmentsFollowEnvironmentRules() = runTest {
        val pending = evaluator(
            coordinator(),
            FakeCollector(DeviceEnvironmentCollection(device, EnvironmentResolution.Pending)),
            FakeDeclaration(CapabilityQueryResult.QueryFailed),
        ).authorize(spec, ExportMode.Composition)
        assertTrue(pending is ExportAuthorization.Denied)
        assertEquals("正在确认当前规格的设备能力，请稍后重试", (pending as ExportAuthorization.Denied).message)

        val incomplete = evaluator(
            coordinator(),
            FakeCollector(DeviceEnvironmentCollection(device, EnvironmentResolution.Incomplete)),
            FakeDeclaration(CapabilityQueryResult.QueryFailed),
        ).authorize(spec, ExportMode.Composition)
        assertTrue(incomplete is ExportAuthorization.Denied)
        assertEquals("设备环境信息不完整，暂不可导出", (incomplete as ExportAuthorization.Denied).message)

        val notQueried = evaluator(
            coordinator(),
            declaration = FakeDeclaration(CapabilityQueryResult.NotQueried),
        ).authorize(spec, ExportMode.Composition)
        assertTrue(notQueried is ExportAuthorization.Denied)
        assertEquals("正在确认当前规格的设备能力，请稍后重试", (notQueried as ExportAuthorization.Denied).message)
    }

    @Test
    fun invalidatedOrSupersededGateResultIsDenied() = runTest {
        val coordinator = coordinator()
        val deferred = CompletableDeferred<CapabilityQueryResult>()
        val declaration = FakeDeclaration(CapabilityQueryResult.Supported(listOf(encoderA)), deferred)
        val gate = evaluator(coordinator, declaration = declaration)

        val first = async { gate.authorize(spec, ExportMode.Composition) }
        runCurrent()
        coordinator.invalidateEnvironment()
        deferred.complete(CapabilityQueryResult.Supported(listOf(encoderA)))
        runCurrent()

        val denied = first.await()
        assertTrue(denied is ExportAuthorization.Denied)
        assertEquals("设备能力策略已过期，请重试", (denied as ExportAuthorization.Denied).message)
    }

    @Test
    fun environmentChangeDoesNotReuseOldVerifiedResult() = runTest {
        val factory = TestCoordinatorFactory(coordinator(registry(record(spec))))
        val collector = FakeCollector(readyCollection)
        val declaration = FakeDeclaration(CapabilityQueryResult.Supported(listOf(encoderA)))
        val gate = ExportAuthorizationEvaluator(factory.coordinator, collector, declaration, scope = Any())

        val allowed = gate.authorize(spec, ExportMode.Composition)
        assertTrue(allowed is ExportAuthorization.Authorized)

        val otherFingerprint = fingerprint.copy(
            avcEncoders = listOf(encoderA),
            buildFingerprint = "other-fingerprint",
        )
        collector.next = DeviceEnvironmentCollection(device, EnvironmentResolution.Ready(otherFingerprint))
        val afterChange = gate.authorize(spec, ExportMode.Composition)
        assertTrue("旧环境 VERIFIED 不得复用", afterChange is ExportAuthorization.Denied)
        assertEquals("当前规格暂不可导出", (afterChange as ExportAuthorization.Denied).message)
    }

    @Test
    fun registryVersionChangeInvalidatesVerificationAndUsesNewSnapshot() = runTest {
        val source = FixedRegistrySourceRegistry(registry(record(spec)))
        val coordinator = CapabilityQueryCoordinator(
            InMemoryDeclarationCache(),
            InMemoryVerificationCache(),
            source,
            RequestGenerationTracker(),
        )
        val gate = evaluator(coordinator)

        val allowed = gate.authorize(spec, ExportMode.Composition)
        assertTrue(allowed is ExportAuthorization.Authorized)

        source.currentSnapshot = registry()
        val afterChange = gate.authorize(spec, ExportMode.Composition)
        assertTrue("Registry 变化后旧 VERIFIED 不得复用", afterChange is ExportAuthorization.Denied)
        assertEquals("当前规格暂不可导出", (afterChange as ExportAuthorization.Denied).message)
    }

    private class TestCoordinatorFactory(val coordinator: CapabilityQueryCoordinator)

    private class FixedRegistrySource(initial: VerifiedOutputRegistry) : RegistryVersionSource {
        override var currentSnapshot: VerifiedOutputRegistry = initial
    }

    private class FixedRegistrySourceRegistry(override var currentSnapshot: VerifiedOutputRegistry) : RegistryVersionSource

    private class FakeCollector(var next: DeviceEnvironmentCollection) : DeviceEnvironmentCollector {
        var calls = 0
        override suspend fun collect(): DeviceEnvironmentCollection {
            calls++
            return next
        }
    }

    private class FakeDeclaration(
        private val result: CapabilityQueryResult,
        private val deferred: CompletableDeferred<CapabilityQueryResult>? = null,
    ) : DeclarationCapabilityQuery {
        override suspend fun query(spec: OutputSpec): CapabilityQueryResult = deferred?.await() ?: result
    }
}
