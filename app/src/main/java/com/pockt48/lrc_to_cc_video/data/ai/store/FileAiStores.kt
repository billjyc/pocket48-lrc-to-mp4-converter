package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 按服务地址 + 账号哈希分目录存放快照，保证账号切换不串读缓存。 */
internal class FileAiSnapshotStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiSnapshotStore {
    private val mutex = Mutex()

    override suspend fun load(scope: AiAccountScope, jobId: String): AiJobSnapshot? = withContext(ioDispatcher) {
        val file = fileFor(scope, jobId)
        if (!file.isFile) return@withContext null
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            return@withContext null
        }
        try {
            AiJsonCodec.decodeSnapshot(text)
        } catch (error: AiContractException) {
            // 损坏或旧格式快照按缓存缺失处理，后续用服务端状态/结果重建，不展示半截数据。
            null
        }
    }

    override suspend fun save(scope: AiAccountScope, snapshot: AiJobSnapshot) {
        val file = fileFor(scope, snapshot.jobId)
        val encoded = AiJsonCodec.encodeSnapshot(snapshot).toByteArray(Charsets.UTF_8)
        withContext(ioDispatcher) {
            mutex.withLock { writeAtomic(file, encoded) }
        }
    }

    private fun fileFor(scope: AiAccountScope, jobId: String): File =
        File(File(rootDirectory, sha256Hex(scope.key())), "${sha256Hex(jobId)}.json")
}

internal class FileAiOperationJournal(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiOperationJournal {
    private val mutex = Mutex()

    override suspend fun load(scope: AiAccountScope, journalKey: String): AiOperationRecord? =
        withContext(ioDispatcher) {
            val file = fileFor(scope, journalKey)
            if (!file.isFile) return@withContext null
            val text = try {
                file.readText(Charsets.UTF_8)
            } catch (error: IOException) {
                return@withContext null
            }
            try {
                AiJsonCodec.decodeOperationRecord(text)
            } catch (error: AiContractException) {
                // 损坏记录按缺失处理，由调用方生成新幂等键；不会发送与旧记录不一致的请求。
                null
            }
        }

    override suspend fun save(scope: AiAccountScope, journalKey: String, record: AiOperationRecord) {
        val file = fileFor(scope, journalKey)
        val encoded = AiJsonCodec.encodeOperationRecord(record).toByteArray(Charsets.UTF_8)
        withContext(ioDispatcher) {
            mutex.withLock { writeAtomic(file, encoded) }
        }
    }

    override suspend fun remove(scope: AiAccountScope, journalKey: String) {
        val file = fileFor(scope, journalKey)
        withContext(ioDispatcher) {
            mutex.withLock {
                if (file.exists() && !file.delete()) throw IOException("幂等记录删除失败")
            }
        }
    }

    private fun fileFor(scope: AiAccountScope, journalKey: String): File =
        File(File(rootDirectory, sha256Hex(scope.key())), "${sha256Hex(journalKey)}.json")
}

internal fun sha256Hex(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    val hex = CharArray(digest.size * 2)
    val digits = "0123456789abcdef"
    digest.forEachIndexed { index, byte ->
        val valueInt = byte.toInt() and 0xFF
        hex[index * 2] = digits[valueInt ushr 4]
        hex[index * 2 + 1] = digits[valueInt and 0x0F]
    }
    return String(hex)
}

internal fun writeAtomic(target: File, bytes: ByteArray) {
    val directory = target.parentFile ?: throw IOException("目标目录无效")
    if (!directory.isDirectory && !directory.mkdirs()) throw IOException("无法创建目录")
    val temp = File(directory, "${target.name}.${UUID.randomUUID()}.tmp")
    try {
        FileOutputStream(temp).use { stream ->
            stream.write(bytes)
            stream.fd.sync()
        }
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (unsupported: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } catch (error: IOException) {
        temp.delete()
        throw error
    }
}
