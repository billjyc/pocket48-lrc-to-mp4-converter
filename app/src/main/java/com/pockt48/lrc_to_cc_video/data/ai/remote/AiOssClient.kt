package com.pockt48.lrc_to_cc_video.data.ai.remote

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

internal sealed interface AiOssPutOutcome {
    data object Uploaded : AiOssPutOutcome

    /** OSS 返回对象已存在（禁止覆盖）；调用方应先调用业务端 complete 核验。 */
    data object ObjectExists : AiOssPutOutcome

    data class Failed(
        val httpStatus: Int?,
        val retryable: Boolean,
        val message: String,
    ) : AiOssPutOutcome
}

/**
 * 私有 OSS 直传客户端：与业务 API 完全隔离。
 * 不携带业务 Bearer，不跟随重定向，原样使用 Grant.headers，按文件真实字节发送。
 */
internal interface AiOssClient {
    suspend fun put(
        grant: AiUploadGrant,
        file: File,
        onProgress: (uploadedBytes: Long) -> Unit = {},
    ): AiOssPutOutcome
}

internal class HttpAiOssClient(
    private val transport: AiHttpTransport,
) : AiOssClient {
    override suspend fun put(
        grant: AiUploadGrant,
        file: File,
        onProgress: (Long) -> Unit,
    ): AiOssPutOutcome {
        if (grant.method != "PUT") {
            return AiOssPutOutcome.Failed(null, retryable = false, message = "OSS 方法必须为 PUT")
        }
        val url = grant.url.toHttpUrlOrNull()
        if (url == null || !url.isHttps) {
            return AiOssPutOutcome.Failed(null, retryable = false, message = "OSS 地址必须为 HTTPS")
        }
        if (!file.isFile) {
            return AiOssPutOutcome.Failed(null, retryable = false, message = "音频文件不存在")
        }
        if (file.length() != grant.sizeBytes) {
            return AiOssPutOutcome.Failed(null, retryable = false, message = "文件大小与授权不一致")
        }
        val builder = Request.Builder().url(url)
        for ((name, value) in grant.headers) {
            if (name.equals("Authorization", ignoreCase = true)) {
                return AiOssPutOutcome.Failed(null, retryable = false, message = "OSS 请求不得携带业务授权")
            }
            builder.header(name, value)
        }
        builder.header("Content-Length", file.length().toString())
        val request = builder.put(ProgressFileRequestBody(file, onProgress)).build()
        val response = try {
            transport.execute(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            return AiOssPutOutcome.Failed(null, retryable = true, message = "OSS 网络请求失败")
        }
        return when (response.code) {
            in 200..299 -> AiOssPutOutcome.Uploaded
            409 -> AiOssPutOutcome.ObjectExists
            in 300..399 -> AiOssPutOutcome.Failed(response.code, retryable = false, message = "OSS 禁止重定向")
            in 500..599 -> AiOssPutOutcome.Failed(response.code, retryable = true, message = "OSS 暂时不可用")
            else -> AiOssPutOutcome.Failed(response.code, retryable = false, message = "OSS 上传失败")
        }
    }
}

/** 流式读取文件并回报已写字节；Content-Type 由 Grant.headers 原样决定。 */
internal class ProgressFileRequestBody(
    private val file: File,
    private val onProgress: (Long) -> Unit,
) : RequestBody() {
    override fun contentType(): MediaType? = null

    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        var written = 0L
        file.inputStream().use { input ->
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                sink.write(chunk, 0, read)
                written += read
                onProgress(written)
            }
        }
        if (written != file.length()) throw IOException("音频文件读取不完整")
    }
}
