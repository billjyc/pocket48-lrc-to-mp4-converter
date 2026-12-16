package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult

/**
 * 编辑器输出规格对应的能力查询状态。
 * 直接保存领域结果（环境解析、声明查询、验证匹配、能力状态、策略决议），
 * 不在 UI 层维护第二套判断规则；加载与失败信息只表达查询生命周期。
 */
internal data class EditorCapabilityState(
    /** 本次能力解析所属项目身份；null 表示尚无活动项目。 */
    val projectId: String? = null,
    val spec: OutputSpec? = null,
    val environment: EnvironmentResolution? = null,
    val declaration: CapabilityQueryResult = CapabilityQueryResult.NotQueried,
    val verifiedMatch: VerifiedMatchResult? = null,
    val capabilityState: CapabilityState? = null,
    val policy: ExportPolicyResolution? = null,
    val loading: Boolean = false,
    val requestToken: Long = 0L,
    val error: String? = null,
)
