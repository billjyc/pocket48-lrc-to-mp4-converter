package com.pockt48.lrc_to_cc_video.data.lrc

import java.io.FilterInputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
internal class LrcSource @Inject constructor(private val client: OkHttpClient) {
    private val replayClient = client.newBuilder().followRedirects(false).build()

    suspend fun fetch(address: String, onProgress: (Int) -> Unit): String {
        val url = address.trim().toHttpUrlOrNull()
            ?: throw IllegalArgumentException("请输入完整的直播分享链接或 LRC 文件链接")
        val liveId = Pocket48Replay.liveId(url)
        if (liveId == null) return fetchFile(client, url, onProgress)

        val lookup = replayClient.newCall(Pocket48Replay.lookupRequest(liveId))
        val danmakuUrl = lookup.readResponse { response, _ -> Pocket48Replay.danmakuUrl(response, liveId) }
        return fetchFile(replayClient, danmakuUrl, onProgress)
    }

    private suspend fun fetchFile(
        client: OkHttpClient,
        url: HttpUrl,
        onProgress: (Int) -> Unit,
    ): String = client.newCall(Request.Builder().url(url).build()).readResponse { response, isActive ->
        if (!response.isSuccessful) throw IOException("下载失败（HTTP ${response.code}）")
        val body = response.body ?: throw IOException("服务器没有返回文件")
        val length = body.contentLength()
        require(length <= Lrc.MAX_BYTES) { "LRC 文件超过 8 MB" }
        val source = body.byteStream()
        val measured = if (length > 0) object : FilterInputStream(source) {
            private var received = 0L
            private var last = -1

            override fun read(buffer: ByteArray, offset: Int, size: Int): Int {
                val count = super.read(buffer, offset, size)
                if (count > 0 && isActive()) {
                    received += count
                    val percent = (received * 100 / length).coerceIn(0, 100).toInt()
                    if (percent != last) {
                        last = percent
                        onProgress(percent)
                    }
                }
                return count
            }
        } else source
        Lrc.readText(measured) {
            if (!isActive()) throw CancellationException("LRC download cancelled")
        }
    }

    private suspend fun <T> Call.readResponse(
        read: (Response, isActive: () -> Boolean) -> T,
    ): T = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    continuation.resume(response.use { read(it) { continuation.isActive } })
                } catch (cancelled: CancellationException) {
                    continuation.cancel(cancelled)
                } catch (error: Exception) {
                    continuation.resumeWithException(error)
                }
            }
        })
    }
}
