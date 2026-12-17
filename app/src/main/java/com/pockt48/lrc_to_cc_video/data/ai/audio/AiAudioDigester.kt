package com.pockt48.lrc_to_cc_video.data.ai.audio

import java.io.File
import java.security.MessageDigest
import java.util.Base64
import javax.inject.Inject
import javax.inject.Named
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class AiAudioDigests(
    val sha256: String,
    val contentMd5: String,
    val sizeBytes: Long,
)

/** 流式计算音频文件 SHA-256 小写十六进制与原始字节 MD5 标准 Base64（含填充）。 */
internal interface AiAudioDigester {
    suspend fun digest(file: File): AiAudioDigests
}

internal class MessageDigestAiAudioDigester @Inject constructor(
    @param:Named("ai") private val ioDispatcher: CoroutineDispatcher,
) : AiAudioDigester {
    override suspend fun digest(file: File): AiAudioDigests = withContext(ioDispatcher) {
        if (!file.isFile) throw java.io.IOException("音频文件不存在：${file.name}")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val md5 = MessageDigest.getInstance("MD5")
        var size = 0L
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                sha256.update(buffer, 0, read)
                md5.update(buffer, 0, read)
                size += read
            }
        }
        AiAudioDigests(
            sha256 = sha256.digest().toLowerHex(),
            contentMd5 = Base64.getEncoder().encodeToString(md5.digest()),
            sizeBytes = size,
        )
    }

    private fun ByteArray.toLowerHex(): String {
        val chars = CharArray(size * 2)
        val digits = "0123456789abcdef"
        forEachIndexed { index, byte ->
            val value = byte.toInt() and 0xFF
            chars[index * 2] = digits[value ushr 4]
            chars[index * 2 + 1] = digits[value and 0x0F]
        }
        return String(chars)
    }
}
