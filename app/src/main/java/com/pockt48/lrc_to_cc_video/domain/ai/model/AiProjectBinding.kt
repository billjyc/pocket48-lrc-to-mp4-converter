package com.pockt48.lrc_to_cc_video.domain.ai.model

/**
 * 账号私有 AI 任务 → 项目绑定。
 * 不包含令牌、签名 URL、云端总结或其他账号推荐文案；仅保存恢复所需的不透明引用。
 */
internal data class AiProjectBinding(
    /** 本地操作 ID：提交前生成并落库，任务 ID 获得后可据此找回绑定。 */
    val operationId: String,
    val projectId: String,
    val assetId: String,
    val fingerprint: String,
    /** 本地上传/分析任务 ID；提交响应前为 null。 */
    val taskId: String? = null,
    /** 服务端分析任务 ID；创建响应到达后补写。 */
    val jobId: String? = null,
    val resultVersion: Long? = null,
    /** 账号私有审核记录的引用（如 jobId），用于在丢失本地状态后恢复调整。 */
    val reviewRef: String? = null,
    /** AI-04：回放直播 ID；仅作为账户内缓存索引，不作跨账号键。 */
    val liveId: String? = null,
    val updatedAtMs: Long = 0L,
)
