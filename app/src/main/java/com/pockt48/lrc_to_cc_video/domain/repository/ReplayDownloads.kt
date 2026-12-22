package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import kotlinx.coroutines.flow.StateFlow

/**
 * 回放下载契约（Phase 10.2 UI 接入）。
 *
 * 只暴露「链接可下载性判断 / 解析 / 提交 / 取消 / 状态」，隐藏 `liveId` 解析与前台服务启动。
 * 任务宿主与状态机由 Data 层实现，UI 只依赖本契约。
 */
internal interface ReplayDownloads {
    /** 分享链接是否为合法可下载的回放链接（仅本地校验，不触发网络）。 */
    fun downloadable(address: String): Boolean

    /** 分享链接对应的下载任务 ID，用于把全局下载状态隔离到当前项目；非回放链接返回 null。 */
    fun taskId(address: String): String?

    /**
     * 若同一回放已有文件有效的本地素材（例如编辑器或 AI 分析已下载完成），返回素材 ID 复用，
     * 避免再次下载整场回放；没有可复用素材时返回 null。
     */
    suspend fun reusableAssetId(address: String): String? = null

    /** 解析分享链接为可下载的媒体来源（查询 getLiveOne，网络）。 */
    suspend fun resolve(address: String): ReplayMediaSource

    /** 提交下载任务；内部启动前台服务。 */
    suspend fun submit(source: ReplayMediaSource)

    /**
     * 用户显式“重新下载”：允许在中断任务分片不可续传时重新解析并下载；
     * 下载器仍按当前播放列表逐片校验复用，只重下缺失、损坏或来源不匹配的分片。
     */
    suspend fun redownload(source: ReplayMediaSource) = submit(source)

    /** 取消进行中的任务。 */
    fun cancel(id: String)

    /** 丢弃某任务的分片缓存与 journal（仅非进行中任务，如删除项目）。 */
    suspend fun discard(id: String)

    /** 下载状态流。 */
    val state: StateFlow<ReplayDownloadState>

    /** 进程重启后恢复上次任务（幂等）。 */
    suspend fun restore()

    /** 只读校验当前中断任务是否具备断点续传条件；不触发网络解析或提交下载。 */
    suspend fun checkResumable(
        id: String,
        expectedLiveId: String? = null,
    ): com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeCheck =
        com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeCheck(
            com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeStatus.NeedsReparse,
        )
}
