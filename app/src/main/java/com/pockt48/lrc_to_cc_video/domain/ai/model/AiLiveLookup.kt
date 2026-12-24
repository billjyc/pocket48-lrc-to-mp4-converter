package com.pockt48.lrc_to_cc_video.domain.ai.model

/** 后端 AI-04 `GET /analysis-jobs/by-live/{live_id}` 的业务状态。 */
internal enum class AiLiveLookupStatus(val wireValue: String) {
    NotFound("not_found"),
    Pending("pending"),
    Completed("completed"),
    PartialFailed("partial_failed"),
    Failed("failed"),
    Cancelled("cancelled"),
    ;

    companion object {
        fun fromWire(value: String): AiLiveLookupStatus? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * 按直播 ID 查询到的云端历史任务。
 * [snapshot] 是客户端按 revision/result_version 规则合并并持久化后的账户私有快照，
 * 不来自网络字段；[result] 为服务端返回的原始结果。
 */
internal data class AiLiveLookup(
    val liveId: String,
    val status: AiLiveLookupStatus,
    val jobId: String? = null,
    val jobStatus: AiJobState? = null,
    val revision: Long? = null,
    val resultVersion: Long? = null,
    val modules: AiModules? = null,
    val warnings: List<String> = emptyList(),
    val error: AiErrorInfo? = null,
    val result: AiAnalysisResult? = null,
    val snapshot: AiJobSnapshot? = null,
)

internal object AiLiveLookupRules {
    private val pattern = Regex("[0-9A-Za-z_-]{1,128}")

    fun isValidLiveId(value: String?): Boolean = value != null && pattern.matches(value)

    /** 从回放素材 sourceId（`replay:<liveId>`）或本地草稿回放信息提取直播 ID。 */
    fun liveIdFromSourceId(sourceId: String?): String? {
        val raw = sourceId?.trim().orEmpty()
        val candidate = if (raw.startsWith("replay:")) raw.removePrefix("replay:") else return null
        return candidate.takeIf(::isValidLiveId)
    }

    /** 旧版本后端未提供 by-live 路由时的 404 归类为能力不支持，而不是网络错误或没有历史结果。 */
    fun isUnsupportedEndpoint(failure: AiFailure): Boolean = when (failure) {
        is AiFailure.InvalidResponse -> failure.httpStatus == 404
        is AiFailure.Api -> failure.status == 404
        else -> false
    }
}
