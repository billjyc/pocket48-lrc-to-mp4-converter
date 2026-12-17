package com.pockt48.lrc_to_cc_video.domain.ai.model

/**
 * 本地持久化的任务快照。
 *
 * - [status] 是已接受的最新服务端状态（按 revision 单调）。
 * - [result] 是本地最新的完整分析结果（按 result_version 只前进）。
 * - [resultSyncPending] 表示服务端已发布更新的 result_version，但本地尚未取得对应完整结果；
 *   即使任务已结束也允许补拉。部分失败时旧结果仍保留可读。
 */
internal data class AiJobSnapshot(
    val jobId: String,
    val status: AiJobStatus,
    val source: AiSourceIdentity?,
    val result: AiAnalysisResult?,
    val resultVersion: Long,
    val resultSyncPending: Boolean,
    val updatedAtMs: Long,
) {
    val latestResultVersion: Long
        get() = maxOf(resultVersion, result?.resultVersion ?: 0L)
}
