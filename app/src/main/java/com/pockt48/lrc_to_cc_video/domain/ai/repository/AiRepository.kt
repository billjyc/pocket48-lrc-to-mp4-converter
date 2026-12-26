package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * AI 功能唯一共享 Repository 契约（AI-01 交付，供 AI-02/后续阶段复用）。
 *
 * 领域层只依赖此接口与纯 Kotlin 模型，不依赖 HTTP、JSON、Android 存储或 OSS。
 * 所有带 Idempotency-Key 的操作都以「账号范围 + 操作标识」落库请求快照与幂等键：
 * 同一账号同一操作在超时、断网、401 或进程重启后恢复时复用同一键和同一请求；
 * 修改参数或用户发起新操作才生成新键。
 */
internal interface AiRepository {
    val session: StateFlow<AiSessionState>
    val capabilities: StateFlow<AiCapabilitiesState>

    /** 进程启动后从安全存储恢复会话；未登录保持 LoggedOut。 */
    suspend fun restoreSession()

    suspend fun login(
        server: AiServiceAddress,
        username: String,
        password: String,
    ): AiCallResult<AiSessionState.Active>

    /** 尽力通知服务端注销；无论远端是否可达都清除本地凭据并回到未登录状态。 */
    suspend fun logout(): AiCallResult<Unit>

    /** 登录或切换服务后重新查询 capabilities；失败时门禁保持关闭。 */
    suspend fun refreshCapabilities(): AiCallResult<AiCapabilities>

    suspend fun declareAudioUpload(
        operationId: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant>

    suspend fun completeAudioUpload(uploadId: String): AiCallResult<AiVerifiedUpload>

    suspend fun discardAudioUpload(uploadId: String): AiCallResult<Unit>

    suspend fun createJob(
        operationId: String,
        request: AiCreateJobRequest,
    ): AiCallResult<AiJobStatus>

    suspend fun retryJob(jobId: String): AiCallResult<AiJobStatus>

    suspend fun cancelJob(jobId: String): AiCallResult<AiJobStatus>

    suspend fun reanalyzeHighlights(
        jobId: String,
        operationId: String,
        request: AiReanalysisRequest,
    ): AiCallResult<AiJobStatus>

    /** 只读获取已发布字幕，不创建付费任务。 */
    suspend fun captions(scope: AiAccountScope, jobId: String): AiCallResult<SpeechTrack> =
        AiCallResult.Failure(AiFailure.CapabilityDisabled("captions"))

    /** 读取当前账号范围下的本地快照；离线可用，未登录或跨账号返回 null。 */
    suspend fun jobSnapshot(jobId: String): AiJobSnapshot?

    /**
     * 拉取最新任务状态；当服务端 result_version 领先或本地结果缺失时补拉结果，
     * 按 revision / result_version 单调合并并持久化。旧响应不会覆盖新状态或结果；
     * 结果拉取失败时保留旧结果并标记待同步，返回失败供界面展示。
     */
    suspend fun syncJob(jobId: String): AiCallResult<AiJobSnapshot>

    /**
     * AI-04：按当前认证账号与直播 ID 查询云端历史分析任务。
     * 只读查询，不创建任务、不上传音频、不触发供应商调用；成功时把任务快照按账户隔离
     * 且按 revision/result_version 单调合并写入本地缓存。
     */
    suspend fun lookupByLive(liveId: String): AiCallResult<AiLiveLookup>

    /** AI-04 Review Fix 01：读取当前认证账号下某任务的云端逐条高光审核记录。 */
    suspend fun highlightReviews(jobId: String): AiCallResult<AiCloudReviewSnapshot>

    /** AI-04 Review Fix 01：以乐观并发与幂等键更新单条云端审核记录。 */
    suspend fun updateHighlightReview(
        jobId: String,
        highlightId: String,
        requestId: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview>

    /** AI-04 FIX-01：批量原子提交待同步审核记录，返回服务端确认后的完整审核快照。 */
    suspend fun updateHighlightReviews(
        jobId: String,
        requestId: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot>
}

/** 安全凭据存储：只保存当前登录账号的令牌与到期时间。 */
internal interface AiCredentialStore {
    suspend fun load(): StoredAiCredentials?

    suspend fun save(credentials: StoredAiCredentials)

    suspend fun clear()
}

internal data class AiSnapshotListResult(
    val snapshots: List<AiJobSnapshot> = emptyList(),
    val unreadable: List<String> = emptyList(),
)

/** 按账号隔离的任务快照存储。 */
internal interface AiSnapshotStore {
    /** D3 Review P1-02：持久化成功后的变更通知；仅通知，不触发网络或业务同步。 */
    val changes: Flow<Unit> get() = emptyFlow()

    suspend fun load(scope: AiAccountScope, jobId: String): AiJobSnapshot?

    suspend fun save(scope: AiAccountScope, snapshot: AiJobSnapshot)

    /** D3-02 只读枚举当前账号快照；不触发服务端同步或恢复任务。 */
    suspend fun listReadOnly(scope: AiAccountScope): AiSnapshotListResult = AiSnapshotListResult()
}

internal sealed interface AiJournalLoadResult {
    data class Found(val record: AiOperationRecord) : AiJournalLoadResult

    data object Missing : AiJournalLoadResult

    /** 读取失败或文件损坏；调用方不得据此生成新幂等键重发不确定操作。 */
    data class Unreadable(val reason: String) : AiJournalLoadResult
}

/** 按账号隔离的幂等操作日志。 */
internal interface AiOperationJournal {
    suspend fun load(scope: AiAccountScope, journalKey: String): AiJournalLoadResult

    /**
     * 原子 CAS：仅当当前记录与 [expected] 完全一致（`null` 表示记录不存在）时，
     * 替换为 [replacement]（`null` 表示删除）。当前记录不可读、不匹配返回 false。
     */
    suspend fun compareAndSet(
        scope: AiAccountScope,
        journalKey: String,
        expected: AiOperationRecord?,
        replacement: AiOperationRecord?,
    ): Boolean
}
