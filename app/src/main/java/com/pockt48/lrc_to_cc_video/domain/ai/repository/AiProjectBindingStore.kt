package com.pockt48.lrc_to_cc_video.domain.ai.repository

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * 账号私有的 AI 任务/项目绑定存储。
 * 以规范化服务地址、账号与任务 ID 隔离；退出只清内存与 SavedState，不删除账号持久记录。
 */
internal interface AiProjectBindingStore {
    /** D3 Review P1-02：绑定写入/更新/删除持久化成功后的变更通知。 */
    val changes: Flow<Unit> get() = emptyFlow()

    suspend fun save(scope: AiAccountScope, binding: AiProjectBinding)

    /** 按本地任务 ID 查询当前账号绑定；其他账号或服务地址不可见。 */
    suspend fun loadByTask(scope: AiAccountScope, taskId: String): AiProjectBinding? = null

    /** 按本地操作 ID 查询当前账号绑定；用于提交响应丢失后的恢复。 */
    suspend fun loadByOperation(scope: AiAccountScope, operationId: String): AiProjectBinding? = null

    /** 按服务端任务 ID 查询当前账号绑定。 */
    suspend fun loadByJob(scope: AiAccountScope, jobId: String): AiProjectBinding? = null

    /** AI-04：按当前账号 + 直播 ID 查询最近一次云端恢复绑定，作为离线缓存索引。 */
    suspend fun loadByLive(scope: AiAccountScope, liveId: String): AiProjectBinding? = null

    /** 列出当前账号仍待补写任务 ID 的本地提交绑定。 */
    suspend fun listPending(scope: AiAccountScope): List<AiProjectBinding> = emptyList()

    suspend fun updateJob(
        scope: AiAccountScope,
        taskId: String,
        jobId: String,
        updatedAtMs: Long,
    ): AiProjectBinding? = null

    suspend fun updateResult(
        scope: AiAccountScope,
        jobId: String,
        resultVersion: Long,
        reviewRef: String?,
        updatedAtMs: Long,
    ): AiProjectBinding? = null

    suspend fun deleteByTask(scope: AiAccountScope, taskId: String)

    /** D3-02 只读枚举当前账号全部绑定；不修改、不猜测其他账号归属。 */
    suspend fun listReadOnly(scope: AiAccountScope): AiProjectBindingListResult = AiProjectBindingListResult()
}

internal data class AiProjectBindingListResult(
    val bindings: List<AiProjectBinding> = emptyList(),
    val unreadable: List<String> = emptyList(),
)

/** 默认无持久化实现（单元测试及禁用后端使用）；不做任何跨账号共享。 */
internal object NoOpAiProjectBindingStore : AiProjectBindingStore {
    override suspend fun save(scope: AiAccountScope, binding: AiProjectBinding) = Unit

    override suspend fun deleteByTask(scope: AiAccountScope, taskId: String) = Unit
}
