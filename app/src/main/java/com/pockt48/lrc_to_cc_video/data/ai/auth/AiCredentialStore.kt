package com.pockt48.lrc_to_cc_video.data.ai.auth

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.data.ai.store.writeAtomic
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiCredentialStore
import java.io.File
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 凭据加解密边界：生产用 Android Keystore，JVM 测试可注入可控实现。 */
internal interface AiCredentialCipher {
    fun encrypt(plaintext: ByteArray): ByteArray

    fun decrypt(blob: ByteArray): ByteArray
}

/**
 * 加密凭据文件存储。文件位于应用私有 noBackup 目录，内容为 AES-GCM 密文的 Base64。
 * 密文不可解（密钥失效或文件损坏）时按未登录处理并清除不可用凭据，要求重新登录。
 */
internal class AiCredentialFileStore(
    private val file: File,
    private val cipher: AiCredentialCipher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiCredentialStore {
    override suspend fun load(): StoredAiCredentials? = withContext(ioDispatcher) {
        if (!file.isFile) return@withContext null
        val blob = try {
            Base64.getDecoder().decode(file.readText(Charsets.US_ASCII).trim())
        } catch (error: IllegalArgumentException) {
            clearUnreadable()
            return@withContext null
        }
        val plaintext = try {
            cipher.decrypt(blob)
        } catch (error: Exception) {
            clearUnreadable()
            return@withContext null
        }
        try {
            AiJsonCodec.decodeCredentials(String(plaintext, Charsets.UTF_8))
        } catch (error: AiContractException) {
            clearUnreadable()
            null
        }
    }

    override suspend fun save(credentials: StoredAiCredentials) {
        val plaintext = AiJsonCodec.encodeCredentials(credentials).toByteArray(Charsets.UTF_8)
        val encrypted = cipher.encrypt(plaintext)
        val encoded = Base64.getEncoder().encodeToString(encrypted).toByteArray(Charsets.US_ASCII)
        withContext(ioDispatcher) { writeAtomic(file, encoded) }
    }

    override suspend fun clear() {
        withContext(ioDispatcher) {
            if (file.exists() && !file.delete()) throw IOException("凭据清除失败")
        }
    }

    private fun clearUnreadable() {
        if (file.exists()) file.delete()
    }
}
