package com.pockt48.lrc_to_cc_video.data.lrc

import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
internal class LrcSource @Inject constructor(private val client: OkHttpClient) {

    suspend fun fetch(address: String): LrcDocument = suspendCancellableCoroutine { continuation ->
        val url = address.trim().toHttpUrlOrNull()
        if (url == null) {
            continuation.resumeWithException(IllegalArgumentException("请输入完整的 HTTP 或 HTTPS 文件链接"))
            return@suspendCancellableCoroutine
        }
        val call = client.newCall(Request.Builder().url(url).build())
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw IOException("下载失败（HTTP ${it.code}）")
                        val body = it.body ?: throw IOException("服务器没有返回文件")
                        require(body.contentLength() <= Lrc.MAX_BYTES) { "LRC 文件超过 8 MB" }
                        Lrc.read(body.byteStream())
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }
}
