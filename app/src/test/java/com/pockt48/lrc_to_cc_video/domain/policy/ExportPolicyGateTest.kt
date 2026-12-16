package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 导出执行门禁只解释既有策略决议，不重复实现策略矩阵。 */
class ExportPolicyGateTest {

    private val spec = OutputSpec(1280, 720, 30)

    @Test
    fun onlyAllowAndAllowWithWarningPermitExecution() {
        assertTrue(ExportPolicyGate.permitsExecution(ExportPolicyResolution.Resolved(ExportPolicy.Allow)))
        assertTrue(ExportPolicyGate.permitsExecution(ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning)))
        assertFalse(ExportPolicyGate.permitsExecution(ExportPolicyResolution.Resolved(ExportPolicy.Block)))
        assertFalse(ExportPolicyGate.permitsExecution(ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide)))
        assertFalse(
            ExportPolicyGate.permitsExecution(
                ExportPolicyResolution.PendingDecision("ambiguous-encoder-match", "reason"),
            ),
        )
        assertFalse(ExportPolicyGate.permitsExecution(null))
    }

    @Test
    fun onlyAllowWithWarningRequiresUserWarningConfirmation() {
        assertFalse(ExportPolicyGate.requiresWarning(ExportPolicyResolution.Resolved(ExportPolicy.Allow)))
        assertTrue(ExportPolicyGate.requiresWarning(ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning)))
        assertFalse(ExportPolicyGate.requiresWarning(ExportPolicyResolution.Resolved(ExportPolicy.Block)))
        assertFalse(ExportPolicyGate.requiresWarning(null))
    }

    @Test
    fun denialMessagesReflectPolicyAndHighestPriorityCause() {
        assertEquals(
            "设备明确不支持当前规格",
            ExportPolicyGate.denialMessage(
                spec = spec.copy(fps = 24),
                environment = EnvironmentResolution.Pending,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
                declaration = CapabilityQueryResult.Unsupported,
            ),
        )
        assertEquals(
            "设备环境信息不完整，暂不可导出",
            ExportPolicyGate.denialMessage(
                spec = spec,
                environment = EnvironmentResolution.Incomplete,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
                declaration = CapabilityQueryResult.Supported(emptyList()),
            ),
        )
        assertEquals(
            "当前帧率需通过设备验证后才能导出",
            ExportPolicyGate.denialMessage(
                spec = spec.copy(fps = 25),
                environment = EnvironmentResolution.Ready(
                    com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint("f", emptyList(), "1", 1),
                ),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
                declaration = CapabilityQueryResult.Supported(emptyList()),
            ),
        )
        assertEquals(
            "当前规格等待人工确认，暂不可导出",
            ExportPolicyGate.denialMessage(
                spec = spec,
                environment = EnvironmentResolution.Ready(
                    com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint("f", emptyList(), "1", 1),
                ),
                policy = ExportPolicyResolution.PendingDecision("query-failed-matched", "reason"),
                declaration = CapabilityQueryResult.QueryFailed,
            ),
        )
        assertEquals(
            "正在确认当前规格的设备能力，请稍后重试",
            ExportPolicyGate.denialMessage(
                spec = spec,
                environment = EnvironmentResolution.Pending,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide),
                declaration = CapabilityQueryResult.NotQueried,
            ),
        )
    }
}
