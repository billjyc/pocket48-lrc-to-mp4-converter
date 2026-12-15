package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.SpecCategory
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ExportPolicyResolver：Rev.2.2 §3.5 / §9.1 / §9.2 决策顺序与策略矩阵。 */
class ExportPolicyResolverTest {

    private val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    private val encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", true)
    private val secondEncoder = EncoderIdentity("c2.android.avc.encoder", false)
    private val environment = DeviceEnvironmentFingerprint(
        buildFingerprint = "fingerprint",
        avcEncoders = listOf(encoder, secondEncoder),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )
    private val ready = EnvironmentResolution.Ready(environment)
    private val supported = CapabilityQueryResult.Supported(listOf(encoder))
    private val record = VerifiedOutputRecord(
        device = device,
        environment = environment,
        encoder = encoder,
        spec = OutputSpec(1280, 720, 30),
        mode = ExportMode.Composition,
        evidenceRef = "evidence-1",
        verifiedAtUtc = "2026-12-15T00:00:00Z",
    )
    private val secondRecord = record.copy(
        encoder = secondEncoder,
        evidenceRef = "evidence-2",
    )
    private val matched = VerifiedMatchResult.Matched(record)
    private val ambiguous = VerifiedMatchResult.Ambiguous(listOf(record, secondRecord))

    private fun resolve(
        fps: Int = 30,
        specCategory: SpecCategory = SpecCategory.StandardPreset,
        environmentResolution: EnvironmentResolution = ready,
        capabilityQueryResult: CapabilityQueryResult = supported,
        verifiedMatchResult: VerifiedMatchResult = matched,
    ): ExportPolicyResolution = ExportPolicyResolver.resolve(
        fps = fps,
        specCategory = specCategory,
        environmentResolution = environmentResolution,
        capabilityQueryResult = capabilityQueryResult,
        verifiedMatchResult = verifiedMatchResult,
    )

    private fun assertResolved(policy: ExportPolicy, actual: ExportPolicyResolution) {
        assertTrue("Expected Resolved($policy) but was $actual", actual is ExportPolicyResolution.Resolved)
        assertEquals(ExportPolicyResolution.Resolved(policy), actual)
    }

    private fun assertPending(decisionId: String, actual: ExportPolicyResolution) {
        assertTrue("Expected PendingDecision but was $actual", actual is ExportPolicyResolution.PendingDecision)
        val pending = actual as ExportPolicyResolution.PendingDecision
        assertEquals(decisionId, pending.decisionId)
        assertTrue(pending.reason.isNotBlank())
    }

    // §3.5.3 A 组：防御性处理覆盖全部帧率，先于 FPS 门禁。
    @Test
    fun defensiveEnvironmentMatchHandlingCoversAllFrameRatesBeforeTheFpsGate() {
        var assertions = 0
        for (fps in listOf(24, 25, 30, 50, 60)) {
            assertResolved(
                ExportPolicy.ResolveThenDecide,
                resolve(fps = fps, verifiedMatchResult = VerifiedMatchResult.EnvironmentPending),
            )
            assertResolved(
                ExportPolicy.Block,
                resolve(fps = fps, verifiedMatchResult = VerifiedMatchResult.EnvironmentIncomplete),
            )
            assertions += 2
        }
        assertEquals(10, assertions)
    }

    // §3.5.3 B 组：环境状态先于防御性与 FPS 判定（非 Unsupported）。
    @Test
    fun environmentStateTakesPrecedenceBeforeDefensiveChecksAndFpsGate() {
        assertResolved(
            ExportPolicy.ResolveThenDecide,
            resolve(
                fps = 24,
                environmentResolution = EnvironmentResolution.Pending,
                verifiedMatchResult = VerifiedMatchResult.EnvironmentPending,
            ),
        )
        assertResolved(
            ExportPolicy.Block,
            resolve(
                fps = 24,
                environmentResolution = EnvironmentResolution.Incomplete,
                verifiedMatchResult = VerifiedMatchResult.EnvironmentIncomplete,
            ),
        )
        assertResolved(
            ExportPolicy.ResolveThenDecide,
            resolve(
                fps = 30,
                environmentResolution = EnvironmentResolution.Pending,
                verifiedMatchResult = VerifiedMatchResult.NotMatched,
            ),
        )
        assertResolved(
            ExportPolicy.Block,
            resolve(
                fps = 30,
                environmentResolution = EnvironmentResolution.Incomplete,
                verifiedMatchResult = matched,
            ),
        )
    }

    // §3.5.3 C 组 13：24/25 FPS 非 Matched 一律 Block，不受 QueryFailed/NotQueried/Supported 与规格类别影响。
    @Test
    fun fpsGateBlocksUnmatched24And25AcrossQueryStatesAndSpecCategories() {
        for (fps in listOf(24, 25)) {
            for (category in SpecCategory.entries) {
                for (query in listOf(
                    CapabilityQueryResult.NotQueried,
                    CapabilityQueryResult.QueryFailed,
                    supported,
                    CapabilityQueryResult.Supported(emptyList()),
                )) {
                    assertResolved(
                        ExportPolicy.Block,
                        resolve(
                            fps = fps,
                            specCategory = category,
                            capabilityQueryResult = query,
                            verifiedMatchResult = VerifiedMatchResult.NotMatched,
                        ),
                    )
                }
            }
        }
    }

    // §3.5.3 C 组 14：24/25 FPS Ambiguous + 非 Unsupported → PendingDecision。
    @Test
    fun fpsGateMapsAmbiguousToPendingDecisionForAllNonUnsupportedQueries() {
        for (fps in listOf(24, 25)) {
            for (query in listOf(
                CapabilityQueryResult.NotQueried,
                CapabilityQueryResult.QueryFailed,
                supported,
            )) {
                assertPending(
                    ExportPolicyResolver.DECISION_AMBIGUOUS_ENCODER_MATCH,
                    resolve(fps = fps, capabilityQueryResult = query, verifiedMatchResult = ambiguous),
                )
            }
        }
    }

    // §3.5.3 C 组 15~18：24/25 FPS Matched 仅通过 FPS 门禁，仍进入通用矩阵。
    @Test
    fun fpsGateLetsMatchedContinueIntoTheGeneralMatrix() {
        assertResolved(ExportPolicy.Allow, resolve(fps = 24, capabilityQueryResult = supported, verifiedMatchResult = matched))
        assertPending(
            ExportPolicyResolver.DECISION_QUERY_FAILED_MATCHED,
            resolve(fps = 24, capabilityQueryResult = CapabilityQueryResult.QueryFailed, verifiedMatchResult = matched),
        )
        assertPending(
            ExportPolicyResolver.DECISION_NOT_QUERIED_MATCHED,
            resolve(fps = 25, capabilityQueryResult = CapabilityQueryResult.NotQueried, verifiedMatchResult = matched),
        )
        assertResolved(
            ExportPolicy.Block,
            resolve(fps = 24, capabilityQueryResult = CapabilityQueryResult.Unsupported, verifiedMatchResult = matched),
        )
    }

    // §3.5.3 D 组：Unsupported 无条件前置硬禁止，完整 3×5×5×3=225 断言。
    @Test
    fun unsupportedAlwaysReturnsBlockAcrossTheFullCrossMatrix() {
        val environments = listOf(
            EnvironmentResolution.Pending,
            EnvironmentResolution.Incomplete,
            ready,
        )
        val matches = listOf(
            VerifiedMatchResult.EnvironmentPending,
            VerifiedMatchResult.EnvironmentIncomplete,
            VerifiedMatchResult.NotMatched,
            matched,
            ambiguous,
        )
        var assertions = 0
        for (environmentResolution in environments) {
            for (match in matches) {
                for (fps in listOf(24, 25, 30, 50, 60)) {
                    for (category in SpecCategory.entries) {
                        assertResolved(
                            ExportPolicy.Block,
                            resolve(
                                fps = fps,
                                specCategory = category,
                                environmentResolution = environmentResolution,
                                capabilityQueryResult = CapabilityQueryResult.Unsupported,
                                verifiedMatchResult = match,
                            ),
                        )
                        assertions++
                    }
                }
            }
        }
        assertEquals(225, assertions)
    }

    // §3.5.3 E 组 34~36：Custom 不绕过 FPS 门禁、D-007、PD-6。
    @Test
    fun customEntryCannotBypassFpsGateAndCompatibilityRulesHold() {
        // 34
        assertResolved(
            ExportPolicy.Block,
            resolve(fps = 24, specCategory = SpecCategory.Custom, verifiedMatchResult = VerifiedMatchResult.NotMatched),
        )
        assertResolved(
            ExportPolicy.Block,
            resolve(fps = 25, specCategory = SpecCategory.Custom, verifiedMatchResult = VerifiedMatchResult.NotMatched),
        )
        assertPending(
            ExportPolicyResolver.DECISION_AMBIGUOUS_ENCODER_MATCH,
            resolve(fps = 24, specCategory = SpecCategory.Custom, verifiedMatchResult = ambiguous),
        )
        // 35
        assertResolved(
            ExportPolicy.AllowWithWarning,
            resolve(fps = 30, capabilityQueryResult = CapabilityQueryResult.QueryFailed, verifiedMatchResult = VerifiedMatchResult.NotMatched),
        )
        // 36：30 FPS + Historical + Unverified（Supported + NotMatched）
        assertResolved(
            ExportPolicy.AllowWithWarning,
            resolve(fps = 30, specCategory = SpecCategory.Historical, capabilityQueryResult = supported, verifiedMatchResult = VerifiedMatchResult.NotMatched),
        )
    }

    // §9.2 通用矩阵（通过环境与 FPS 门禁后）。
    @Test
    fun generalMatrixMatchesSection92ForAllNonGatedFrameRates() {
        val pendingAmbiguous = "ambiguous-encoder-match"
        val pendingQueryFailed = "query-failed-matched"
        val pendingNotQueried = "not-queried-matched"

        data class MatrixRow(
            val query: CapabilityQueryResult,
            val match: VerifiedMatchResult,
            val standard: ExportPolicyResolution,
            val historicalOrCustom: ExportPolicyResolution,
        )

        val rows = listOf(
            MatrixRow(
                CapabilityQueryResult.NotQueried,
                VerifiedMatchResult.NotMatched,
                ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide),
                ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide),
            ),
            MatrixRow(
                CapabilityQueryResult.NotQueried,
                matched,
                ExportPolicyResolution.PendingDecision(pendingNotQueried, "reason"),
                ExportPolicyResolution.PendingDecision(pendingNotQueried, "reason"),
            ),
            MatrixRow(
                CapabilityQueryResult.NotQueried,
                ambiguous,
                ExportPolicyResolution.PendingDecision(pendingAmbiguous, "reason"),
                ExportPolicyResolution.PendingDecision(pendingAmbiguous, "reason"),
            ),
            MatrixRow(
                CapabilityQueryResult.QueryFailed,
                VerifiedMatchResult.NotMatched,
                ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
                ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
            ),
            MatrixRow(
                CapabilityQueryResult.QueryFailed,
                matched,
                ExportPolicyResolution.PendingDecision(pendingQueryFailed, "reason"),
                ExportPolicyResolution.PendingDecision(pendingQueryFailed, "reason"),
            ),
            MatrixRow(
                CapabilityQueryResult.QueryFailed,
                ambiguous,
                ExportPolicyResolution.PendingDecision(pendingAmbiguous, "reason"),
                ExportPolicyResolution.PendingDecision(pendingAmbiguous, "reason"),
            ),
            MatrixRow(
                CapabilityQueryResult.Unsupported,
                VerifiedMatchResult.NotMatched,
                ExportPolicyResolution.Resolved(ExportPolicy.Block),
                ExportPolicyResolution.Resolved(ExportPolicy.Block),
            ),
            MatrixRow(
                CapabilityQueryResult.Unsupported,
                matched,
                ExportPolicyResolution.Resolved(ExportPolicy.Block),
                ExportPolicyResolution.Resolved(ExportPolicy.Block),
            ),
            MatrixRow(
                CapabilityQueryResult.Unsupported,
                ambiguous,
                ExportPolicyResolution.Resolved(ExportPolicy.Block),
                ExportPolicyResolution.Resolved(ExportPolicy.Block),
            ),
            MatrixRow(
                supported,
                VerifiedMatchResult.NotMatched,
                ExportPolicyResolution.Resolved(ExportPolicy.Block),
                ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
            ),
            MatrixRow(
                supported,
                matched,
                ExportPolicyResolution.Resolved(ExportPolicy.Allow),
                ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
            MatrixRow(
                supported,
                ambiguous,
                ExportPolicyResolution.PendingDecision(pendingAmbiguous, "reason"),
                ExportPolicyResolution.PendingDecision(pendingAmbiguous, "reason"),
            ),
        )

        for (fps in listOf(30, 50, 60)) {
            for (row in rows) {
                assertMatches(row.standard, resolve(
                    fps = fps,
                    specCategory = SpecCategory.StandardPreset,
                    capabilityQueryResult = row.query,
                    verifiedMatchResult = row.match,
                ))
                for (category in listOf(SpecCategory.Historical, SpecCategory.Custom)) {
                    assertMatches(row.historicalOrCustom, resolve(
                        fps = fps,
                        specCategory = category,
                        capabilityQueryResult = row.query,
                        verifiedMatchResult = row.match,
                    ))
                }
            }
        }
    }

    @Test
    fun pendingDecisionIsNeverSilentlyConvertedIntoAnAllowOrDecidedPolicy() {
        val pending = resolve(
            fps = 30,
            capabilityQueryResult = CapabilityQueryResult.QueryFailed,
            verifiedMatchResult = matched,
        )

        assertTrue(pending is ExportPolicyResolution.PendingDecision)
        assertNotEquals(ExportPolicyResolution.Resolved(ExportPolicy.Allow), pending)
        assertNotEquals(ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning), pending)
        assertNotEquals(ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide), pending)
        assertNotEquals(ExportPolicyResolution.Resolved(ExportPolicy.Block), pending)
    }

    private fun assertMatches(expected: ExportPolicyResolution, actual: ExportPolicyResolution) {
        when (expected) {
            is ExportPolicyResolution.Resolved -> assertResolved(expected.policy, actual)
            is ExportPolicyResolution.PendingDecision -> assertPending(expected.decisionId, actual)
        }
    }
}
