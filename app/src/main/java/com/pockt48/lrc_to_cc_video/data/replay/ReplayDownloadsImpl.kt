package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import com.pockt48.lrc_to_cc_video.data.lrc.Pocket48Replay
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.StateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * [ReplayDownloads] 的 Data 层实现：把分享链接解析、任务提交与前台服务启动收拢在此，
 * 复用已落地的 [ReplaySourceResolver] 与 [ReplayDownloadCoordinator]，不复制下载逻辑。
 */
@Singleton
internal class ReplayDownloadsImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val resolver: ReplaySourceResolver,
    private val coordinator: ReplayDownloadCoordinator,
    private val assets: VideoAssets,
) : ReplayDownloads {
    override fun downloadable(address: String): Boolean = liveId(address) != null

    override fun taskId(address: String): String? = liveId(address)?.let(coordinator::taskId)

    override suspend fun reusableAssetId(address: String): String? {
        val id = liveId(address) ?: return null
        return assets.findReusableBySourceId("replay:$id")?.id
    }

    override suspend fun resolve(address: String): ReplayMediaSource {
        val liveId = liveId(address)
            ?: throw IllegalArgumentException("请输入有效的口袋48回放分享链接")
        return resolver.resolve(liveId)
    }

    override suspend fun submit(source: ReplayMediaSource) = coordinator.submit(source) { id ->
        ContextCompat.startForegroundService(
            context,
            ReplayDownloadService.intent(context, id, coordinator.activeAttemptFor(id)),
        )
    }

    override suspend fun redownload(source: ReplayMediaSource) = coordinator.redownload(source) { id ->
        ContextCompat.startForegroundService(
            context,
            ReplayDownloadService.intent(context, id, coordinator.activeAttemptFor(id)),
        )
    }

    override fun cancel(id: String) {
        try {
            context.startService(
                ReplayDownloadService.cancelIntent(context, id, coordinator.activeAttemptFor(id)),
            )
        } catch (error: Exception) {
            Log.w(TAG, "Could not cancel replay download $id", error)
        }
    }

    override suspend fun discard(id: String) = coordinator.discard(id)

    override val state: StateFlow<ReplayDownloadState> get() = coordinator.state

    override suspend fun restore() = coordinator.restore()

    override suspend fun checkResumable(
        id: String,
        expectedLiveId: String?,
    ): com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeCheck =
        coordinator.checkResumable(id, expectedLiveId)

    private fun liveId(address: String): String? {
        val url = address.trim().toHttpUrlOrNull() ?: return null
        return try {
            Pocket48Replay.liveId(url)
        } catch (invalid: IllegalArgumentException) {
            null
        }
    }

    private companion object {
        const val TAG = "ReplayDownloads"
    }
}
