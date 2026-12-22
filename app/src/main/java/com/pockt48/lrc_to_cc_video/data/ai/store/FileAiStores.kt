package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.domain.ai.AiJobSnapshotRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiJournalLoadResult
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotListResult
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 按服务地址 + 账号哈希分目录存放快照，保证账号切换不串读缓存。 */
internal class FileAiSnapshotStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiSnapshotStore {
    private val mutex = Mutex()
    private val revisions = MutableStateFlow(0L)
    override val changes: Flow<Unit> = revisions.drop(1).map { }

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
            mutex.withLock {
                val existing = if (file.isFile) {
                    try {
                        AiJsonCodec.decodeSnapshot(file.readText(Charsets.UTF_8))
                    } catch (_: Exception) {
                        null
                    }
                } else null
                if (!AiJobSnapshotRules.acceptsSnapshotWrite(existing, snapshot)) return@withLock
                file.parentFile?.takeIf { !it.isDirectory }?.mkdirs()
                writeAtomic(file, encoded)
                // 持久化成功后再通知只读消费者，避免读取半完成记录。
                revisions.value = revisions.value + 1L
            }
        }
    }

    override suspend fun listReadOnly(scope: AiAccountScope): AiSnapshotListResult = withContext(ioDispatcher) {
        val dir = File(rootDirectory, sha256Hex(scope.key()))
        if (!dir.exists()) return@withContext AiSnapshotListResult()
        if (!dir.isDirectory) return@withContext AiSnapshotListResult(unreadable = listOf("快照目录不可读"))
        val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?: return@withContext AiSnapshotListResult(unreadable = listOf("无法列出快照目录"))
        val snapshots = ArrayList<AiJobSnapshot>(files.size)
        val errors = ArrayList<String>()
        for (file in files) {
            try {
                snapshots += AiJsonCodec.decodeSnapshot(file.readText(Charsets.UTF_8))
            } catch (_: Exception) {
                errors += "快照记录损坏"
            }
        }
        AiSnapshotListResult(snapshots, errors)
    }

    private fun fileFor(scope: AiAccountScope, jobId: String): File =
        File(File(rootDirectory, sha256Hex(scope.key())), "${sha256Hex(jobId)}.json")
}

internal class FileAiOperationJournal(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiOperationJournal {
    private val mutex = Mutex()

    override suspend fun load(scope: AiAccountScope, journalKey: String): AiJournalLoadResult =
        withContext(ioDispatcher) {
            read(fileFor(scope, journalKey))
        }

    override suspend fun compareAndSet(
        scope: AiAccountScope,
        journalKey: String,
        expected: AiOperationRecord?,
        replacement: AiOperationRecord?,
    ): Boolean = withContext(ioDispatcher) {
        mutex.withLock {
            val file = fileFor(scope, journalKey)
            val current = when (val loaded = read(file)) {
                AiJournalLoadResult.Missing -> null
                is AiJournalLoadResult.Found -> loaded.record
                is AiJournalLoadResult.Unreadable -> return@withLock false
            }
            if (current != expected) return@withLock false
            if (replacement == null) {
                if (file.exists() && !file.delete()) throw IOException("幂等记录删除失败")
            } else {
                val encoded = AiJsonCodec.encodeOperationRecord(replacement).toByteArray(Charsets.UTF_8)
                writeAtomic(file, encoded)
            }
            true
        }
    }

    private fun read(file: File): AiJournalLoadResult {
        if (!file.exists()) return AiJournalLoadResult.Missing
        if (!file.isFile) return AiJournalLoadResult.Unreadable("记录路径不是普通文件")
        return try {
            val text = file.readText(Charsets.UTF_8)
            AiJournalLoadResult.Found(AiJsonCodec.decodeOperationRecord(text))
        } catch (error: IOException) {
            AiJournalLoadResult.Unreadable("记录读取失败")
        } catch (error: AiContractException) {
            AiJournalLoadResult.Unreadable("记录内容损坏")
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
