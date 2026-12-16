package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 警告确认令牌：绑定计划与授权上下文、单次消费、可撤销，不依赖布尔旁路。 */
class ExportWarningAuthorityTest {

    private val plan = ExportPlan(
        timeline = listOf(Comment(300, "观众", "内容")),
        style = VideoStyle(size = VideoSize.MEDIUM),
        clip = ExportClip(0, 6_000_000, true, 30),
        mode = ExportMode.PureDanmu,
    )

    private fun context(registryHash: String = "registry-1", envBuild: String = "build-1") =
        ExportAuthorizationContext(
            device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
            environmentResolution = EnvironmentResolution.Ready(
                com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint(
                    buildFingerprint = envBuild,
                    avcEncoders = emptyList(),
                    media3Version = "1.11.1",
                    pipelineVersion = 1,
                ),
            ),
            registryVersion = RegistryVersion(1, registryHash),
            policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
            declaration = CapabilityQueryResult.QueryFailed,
            verifiedMatch = VerifiedMatchResult.NotMatched,
        )

    @Test
    fun tokenIsBoundToPlanAndAuthorizationContextAndSingleUse() {
        val authority = ExportWarningAuthority()
        val binding = ExportExecutionBinding.of(plan, context())
        val token = authority.issue(binding)

        assertEquals(1, authority.activeCount)
        assertTrue(authority.matches(token, binding))
        assertTrue(authority.consume(token, binding))
        assertEquals(0, authority.activeCount)
        assertFalse("令牌一次使用后不得再次授权", authority.matches(token, binding))
        assertFalse(authority.consume(token, binding))
    }

    @Test
    fun tokenDoesNotMatchChangedPlanOrContextAndCanBeRevoked() {
        val authority = ExportWarningAuthority()
        val binding = ExportExecutionBinding.of(plan, context())
        val token = authority.issue(binding)

        assertFalse(
            "计划内容变化旧令牌失效",
            authority.matches(
                token,
                ExportExecutionBinding.of(plan.copy(clip = ExportClip(0, 3_000_000, true, 30)), context()),
            ),
        )
        assertFalse("环境变化旧令牌失效", authority.matches(token, ExportExecutionBinding.of(plan, context(envBuild = "build-2"))))
        assertFalse("Registry 变化旧令牌失效", authority.matches(token, ExportExecutionBinding.of(plan, context(registryHash = "registry-2"))))

        authority.revoke(token)
        assertEquals(0, authority.activeCount)
        assertFalse(authority.matches(token, binding))
    }
}
