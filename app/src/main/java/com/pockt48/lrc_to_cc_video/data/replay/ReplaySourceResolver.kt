package com.pockt48.lrc_to_cc_video.data.replay

import com.pockt48.lrc_to_cc_video.data.lrc.Pocket48Replay
import com.pockt48.lrc_to_cc_video.data.replay.hls.awaitResponse
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * 把 `liveId` 解析成可下载的回放来源。
 *
 * 只做「查询 + 校验 + 取播放列表地址」，不下载任何媒体字节；
 * host 白名单与分享链接校验分别由 [Pocket48Replay] 负责。
 */
@Singleton
internal class ReplaySourceResolver @Inject constructor(
    @param:Named("download") private val client: OkHttpClient,
) {
    suspend fun resolve(liveId: String): ReplayMediaSource = withContext(Dispatchers.IO) {
        val response = client.newCall(Pocket48Replay.lookupRequest(liveId)).awaitResponse()
        response.use { result ->
            val content = Pocket48Replay.content(result, liveId)
            val playlist = Pocket48Replay.mediaUrl(result, liveId)
            ReplayMediaSource(
                liveId = liveId,
                playlistUrl = playlist.toString(),
                title = content.title,
                streamerName = content.streamerName,
                startedAtMs = content.startedAtMs,
            )
        }
    }
}
