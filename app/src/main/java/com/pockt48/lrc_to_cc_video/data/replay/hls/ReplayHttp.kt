package com.pockt48.lrc_to_cc_video.data.replay.hls

import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * 带取消语义的 OkHttp 调用。
 *
 * 协程取消时立即 `Call.cancel()`，让阻塞中的 `execute()` 马上抛错，
 * 不必等连接/读超时；这是「取消要真的停」的基础。
 */
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { runCatching { cancel() } }
    continuation.resumeWith(runCatching { execute() })
}

/** 读取小体积文本（播放列表），超过 [maxBytes] 直接拒绝，避免被异常响应拖垮。 */
internal suspend fun OkHttpClient.fetchText(request: Request, maxBytes: Long): String {
    val response = newCall(request).awaitResponse()
    response.use { result ->
        if (!result.isSuccessful) throw IOException("请求失败（HTTP ${result.code}）")
        val body = result.body ?: throw IOException("响应为空")
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        body.byteStream().use { stream ->
            while (true) {
                val read = stream.read(chunk)
                if (read < 0) break
                buffer.write(chunk, 0, read)
                if (buffer.size() > maxBytes) throw IOException("响应超过允许大小")
            }
        }
        return buffer.toString(Charsets.UTF_8.name())
    }
}
