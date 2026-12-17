package com.pockt48.lrc_to_cc_video.data.ai.remote

import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** 网络传输的最小边界，便于使用确定性 Fake 验证请求构造与响应解析。 */
internal data class AiHttpResponse(
    val code: Int,
    val body: String?,
)

internal interface AiHttpTransport {
    /** 执行请求；取消传播 CancellationException，I/O 失败抛 IOException。 */
    suspend fun execute(request: Request): AiHttpResponse
}

internal class OkHttpAiHttpTransport(
    private val client: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxResponseBytes: Long = DEFAULT_MAX_RESPONSE_BYTES,
) : AiHttpTransport {
    override suspend fun execute(request: Request): AiHttpResponse = withContext(ioDispatcher) {
        val call = client.newCall(request)
        try {
            val response = await(call)
            response.use { result ->
                val body = result.body ?: return@use AiHttpResponse(result.code, null)
                body.byteStream().use { stream ->
                    val buffer = ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val read = stream.read(chunk)
                        if (read < 0) break
                        if (buffer.size() + read > maxResponseBytes) {
                            throw IOException("响应超过允许大小")
                        }
                        buffer.write(chunk, 0, read)
                    }
                    AiHttpResponse(result.code, buffer.toString(Charsets.UTF_8.name()))
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        }
    }

    private suspend fun await(call: Call): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { runCatching { call.cancel() } }
        continuation.resumeWith(runCatching { call.execute() })
    }

    private companion object {
        const val DEFAULT_MAX_RESPONSE_BYTES = 4L * 1024 * 1024
    }
}
