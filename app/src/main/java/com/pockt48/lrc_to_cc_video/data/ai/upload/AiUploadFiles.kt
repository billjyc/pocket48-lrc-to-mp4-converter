package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.store.sha256Hex
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 任务音频临时文件与缓存命名。缓存键包含源指纹、音轨策略、处理参数和版本；
 * 不同任务/不同源指纹不会错误复用同一音频文件。
 */
internal class AiUploadFiles(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val availableSpace: (File) -> Long = { it.usableSpace },
) {
    fun taskDirectory(scope: AiAccountScope, taskId: String): File =
        File(File(rootDirectory, sha256Hex(scope.key())), sha256Hex(taskId))

    fun audioFile(scope: AiAccountScope, taskId: String, sourceFingerprint: String): File =
        File(taskDirectory(scope, taskId), "${audioCacheKey(sourceFingerprint)}.m4a")

    fun audioCacheKey(sourceFingerprint: String): String =
        sha256Hex("$sourceFingerprint|track=aac|normalize=v1")

    fun availableBytes(): Long = rootDirectory.takeIf { it.exists() }?.usableSpace
        ?: rootDirectory.parentFile?.usableSpace
        ?: 0L

    suspend fun deleteTaskFiles(scope: AiAccountScope, taskId: String) {
        withContext(ioDispatcher) {
            val directory = taskDirectory(scope, taskId)
            if (directory.exists()) {
                directory.listFiles()?.forEach { file -> file.delete() }
                if (directory.exists() && !directory.delete()) {
                    // 非空目录清理失败时保留目录，后续恢复可继续清理；不删除用户原素材。
                    return@withContext
                }
            }
        }
    }

    suspend fun deleteAudioFile(scope: AiAccountScope, taskId: String, sourceFingerprint: String) {
        withContext(ioDispatcher) {
            val file = audioFile(scope, taskId, sourceFingerprint)
            if (file.exists() && !file.delete()) throw IOException("无法清理音频临时文件")
        }
    }
}

internal fun AiAccountScope.key(): String = "${server.baseUrl}\n$account"
