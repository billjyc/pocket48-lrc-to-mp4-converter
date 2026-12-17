package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.store.sha256Hex
import com.pockt48.lrc_to_cc_video.data.ai.store.writeAtomic
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal interface AiUploadTaskStore {
    suspend fun save(scope: AiAccountScope, record: AiUploadTaskRecord)

    suspend fun load(scope: AiAccountScope, taskId: String): AiUploadTaskRecord?

    suspend fun list(scope: AiAccountScope): List<AiUploadTaskRecord>

    suspend fun delete(scope: AiAccountScope, taskId: String)
}

/** 按服务地址 + 账号哈希隔离的本地任务记录存储，用于进程重启恢复任务身份。 */
internal class FileAiUploadTaskStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiUploadTaskStore {
    private val mutex = Mutex()

    override suspend fun save(scope: AiAccountScope, record: AiUploadTaskRecord) {
        val file = fileFor(scope, record.taskId)
        val encoded = AiUploadTaskCodec.encode(record).toByteArray(Charsets.UTF_8)
        withContext(ioDispatcher) {
            mutex.withLock { writeAtomic(file, encoded) }
        }
    }

    override suspend fun load(scope: AiAccountScope, taskId: String): AiUploadTaskRecord? =
        withContext(ioDispatcher) {
            mutex.withLock { read(fileFor(scope, taskId)) }
        }

    override suspend fun list(scope: AiAccountScope): List<AiUploadTaskRecord> =
        withContext(ioDispatcher) {
            mutex.withLock {
                val directory = File(rootDirectory, sha256Hex(scope.key()))
                if (!directory.isDirectory) return@withLock emptyList()
                directory.listFiles { file -> file.isFile && file.name.endsWith(".json") }
                    .orEmpty()
                    .mapNotNull { file -> read(file) }
            }
        }

    override suspend fun delete(scope: AiAccountScope, taskId: String) {
        val file = fileFor(scope, taskId)
        withContext(ioDispatcher) {
            mutex.withLock {
                if (file.exists() && !file.delete()) throw IOException("任务记录删除失败")
            }
        }
    }

    private fun read(file: File): AiUploadTaskRecord? {
        if (!file.isFile) return null
        return try {
            AiUploadTaskCodec.decode(file.readText(Charsets.UTF_8))
        } catch (error: IOException) {
            null
        } catch (error: AiContractException) {
            // 损坏记录不参与恢复；保留文件供诊断，不会伪造任务或重复创建远端任务。
            null
        }
    }

    private fun fileFor(scope: AiAccountScope, taskId: String): File =
        File(File(rootDirectory, sha256Hex(scope.key())), "${sha256Hex(taskId)}.json")
}

internal class InMemoryAiUploadTaskStore : AiUploadTaskStore {
    private val mutex = Mutex()
    private val records = HashMap<Pair<String, String>, AiUploadTaskRecord>()

    override suspend fun save(scope: AiAccountScope, record: AiUploadTaskRecord) {
        mutex.withLock { records[scope.key() to record.taskId] = record }
    }

    override suspend fun load(scope: AiAccountScope, taskId: String): AiUploadTaskRecord? =
        mutex.withLock { records[scope.key() to taskId] }

    override suspend fun list(scope: AiAccountScope): List<AiUploadTaskRecord> =
        mutex.withLock {
            records.filterKeys { it.first == scope.key() }.values.toList()
        }

    override suspend fun delete(scope: AiAccountScope, taskId: String) {
        mutex.withLock { records.remove(scope.key() to taskId) }
    }
}
