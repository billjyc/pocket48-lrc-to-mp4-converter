package com.pockt48.lrc_to_cc_video.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** ExportPolicyResolution 区分已决策略与待裁决组合。 */
class ExportPolicyResolutionTest {

    @Test
    fun exportPolicyKeepsItsFourFrozenValues() {
        assertEquals(
            listOf(
                ExportPolicy.Allow,
                ExportPolicy.AllowWithWarning,
                ExportPolicy.Block,
                ExportPolicy.ResolveThenDecide,
            ),
            ExportPolicy.entries.toList(),
        )
    }

    @Test
    fun specCategoryKeepsItsThreeFrozenValues() {
        assertEquals(
            listOf(SpecCategory.StandardPreset, SpecCategory.Historical, SpecCategory.Custom),
            SpecCategory.entries.toList(),
        )
    }

    @Test
    fun resolvedCarriesTheDecidedPolicy() {
        val allow = ExportPolicyResolution.Resolved(ExportPolicy.Allow)

        assertEquals(ExportPolicy.Allow, allow.policy)
        assertEquals(allow, ExportPolicyResolution.Resolved(ExportPolicy.Allow))
    }

    @Test
    fun pendingDecisionCarriesDecisionIdAndReason() {
        val pending = ExportPolicyResolution.PendingDecision(
            decisionId = "ambiguous-encoder-match",
            reason = "多条候选记录待人工裁决",
        )

        assertEquals("ambiguous-encoder-match", pending.decisionId)
        assertEquals("多条候选记录待人工裁决", pending.reason)
    }

    @Test
    fun pendingDecisionIsNotSilentlyConvertedIntoADecidedPolicy() {
        val pending = ExportPolicyResolution.PendingDecision("ambiguous-encoder-match", "reason")

        assertNotEquals(pending, ExportPolicyResolution.Resolved(ExportPolicy.Allow))
        assertNotEquals(pending, ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning))
        assertNotEquals(pending, ExportPolicyResolution.Resolved(ExportPolicy.Block))
        assertNotEquals(pending, ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide))
    }

    @Test
    fun resolveThenDecideAndPendingDecisionAreDistinct() {
        assertNotEquals(
            ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide),
            ExportPolicyResolution.PendingDecision("query-failed-matched", "reason"),
        )
    }
}
