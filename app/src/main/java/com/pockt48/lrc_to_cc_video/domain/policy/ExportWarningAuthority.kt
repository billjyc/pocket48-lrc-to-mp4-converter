package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

/** 本次授权所依据的完整环境/Registry/策略上下文；任一变化都必须使旧确认失效。 */
internal data class ExportAuthorizationContext(
    val device: DeviceIdentity,
    val environmentResolution: EnvironmentResolution,
    val registryVersion: RegistryVersion,
    val policy: ExportPolicyResolution,
    val declaration: CapabilityQueryResult,
    val verifiedMatch: VerifiedMatchResult,
)

/** 导出快照、计划内容与授权上下文的不可变绑定。 */
internal data class ExportExecutionBinding(
    val spec: OutputSpec,
    val mode: ExportMode,
    val clipStartUs: Long,
    val clipEndUs: Long,
    val keepContext: Boolean,
    val frameRateAuthorized: Boolean,
    val style: VideoStyle,
    val timeline: List<Comment>,
    val outputFolder: String,
    val video: VideoAsset?,
    val projectName: String?,
    val authorization: ExportAuthorizationContext,
) {
    companion object {
        fun of(plan: ExportPlan, authorization: ExportAuthorizationContext) = ExportExecutionBinding(
            spec = OutputSpec(plan.style.size.width, plan.style.size.height, plan.frameRateFps),
            mode = plan.mode,
            clipStartUs = plan.clip.startUs,
            clipEndUs = plan.clip.endUs,
            keepContext = plan.clip.keepContext,
            frameRateAuthorized = plan.frameRateAuthorized,
            style = plan.style,
            timeline = plan.timeline.toList(),
            outputFolder = plan.outputFolder,
            video = plan.video,
            projectName = plan.projectName,
            authorization = authorization,
        )
    }
}

/**
 * 用户警告确认的持有者（进程内单例）：
 * - 只有经过 ViewModel 重新授权后由用户确认，才会签发不可伪造的 token；
 * - token 与导出计划内容及授权上下文（环境、RegistryVersion、策略、声明/匹配结果）强绑定；
 * - 执行层重新授权并重建绑定后必须完全一致才允许执行，旧确认自动失效；
 * - 不提供任何“warningConfirmed=true”布尔旁路。
 */
internal class ExportWarningAuthority {
    private val lock = Any()
    private var sequence = 0L
    private val active = LinkedHashMap<String, ExportExecutionBinding>()

    fun issue(binding: ExportExecutionBinding): String = synchronized(lock) {
        val token = "warning-confirm-${++sequence}"
        active[token] = binding
        while (active.size > MAX_ACTIVE) {
            val oldest = active.keys.firstOrNull() ?: break
            active.remove(oldest)
        }
        token
    }

    fun matches(token: String?, binding: ExportExecutionBinding): Boolean = synchronized(lock) {
        !token.isNullOrBlank() && active[token] == binding
    }

    fun consume(token: String?, binding: ExportExecutionBinding): Boolean = synchronized(lock) {
        if (token.isNullOrBlank()) return false
        if (active[token] != binding) return false
        active.remove(token)
        true
    }

    fun revoke(token: String?) {
        if (token.isNullOrBlank()) return
        synchronized(lock) { active.remove(token) }
    }

    /** 当前未消费/未撤销的确认数量（诊断与测试断言用）。 */
    val activeCount: Int get() = synchronized(lock) { active.size }

    private companion object {
        const val MAX_ACTIVE = 64
    }
}
