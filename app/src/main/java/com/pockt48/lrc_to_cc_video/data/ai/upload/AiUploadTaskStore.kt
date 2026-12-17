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

internal sealed interface AiUploadTaskLoadResult {
    data class Found(val record: AiUploadTaskRecord) : AiUploadTaskLoadResult
    data object Missing : AiUploadTaskLoadResult
    data class Unreadable(val reason: String) : AiUploadTaskLoadResult
}

internal sealed interface AiUploadTaskListResult {
    data class Loaded(val records: List<AiUploadTaskRecord>) : AiUploadTaskListResult
    data class Unreadable(val reason: String) : AiUploadTaskListResult
}

internal interface AiUploadTaskStore {
    suspend fun save(scope: AiAccountScope, record: AiUploadTaskRecord)

    suspend fun load(scope: AiAccountScope, taskId: String): AiUploadTaskLoadResult

    suspend fun list(scope: AiAccountScope): AiUploadTaskListResult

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

    override suspend fun load(scope: AiAccountScope, taskId: String): AiUploadTaskLoadResult =
        withContext(ioDispatcher) {
            mutex.withLock { read(fileFor(scope, taskId)) }
        }

    override suspend fun list(scope: AiAccountScope): AiUploadTaskListResult =
        withContext(ioDispatcher) {
            mutex.withLock {
                val directory = File(rootDirectory, sha256Hex(scope.key()))
                if (!directory.exists()) return@withLock AiUploadTaskListResult.Loaded(emptyList())
                if (!directory.isDirectory) return@withLock AiUploadTaskListResult.Unreadable("任务目录不是普通目录")
                val files = directory.listFiles { file -> file.isFile && file.name.endsWith(".json") }
                    ?: return@withLock AiUploadTaskListResult.Unreadable("无法列出任务目录")
                val records = ArrayList<AiUploadTaskRecord>(files.size)
                for (file in files) {
                    when (val read = read(file)) {
                        is AiUploadTaskLoadResult.Found -> records += read.record
                        AiUploadTaskLoadResult.Missing -> Unit
                        is AiUploadTaskLoadResult.Unreadable -> return@withLock AiUploadTaskListResult.Unreadable(read.reason)
                    }
                }
                // 目录中无法读取的条目同样按不可读处理，避免把损坏记录当作不存在。
                val entries = directory.listFiles().orEmpty()
                if (entries.any { !it.isFile && it.name.endsWith(".json") }) {
                    return@withLock AiUploadTaskListResult.Unreadable("任务记录不是普通文件")
                }
                AiUploadTaskListResult.Loaded(records)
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

    private fun read(file: File): AiUploadTaskLoadResult {
        if (!file.exists()) return AiUploadTaskLoadResult.Missing
        if (!file.isFile) return AiUploadTaskLoadResult.Unreadable("任务记录不是普通文件")
        return try {
            AiUploadTaskLoadResult.Found(AiUploadTaskCodec.decode(file.readText(Charsets.UTF_8)))
        } catch (error: IOException) {
            AiUploadTaskLoadResult.Unreadable("任务记录读取失败")
        } catch (error: AiContractException) {
            AiUploadTaskLoadResult.Unreadable("任务记录内容损坏")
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

    override suspend fun load(scope: AiAccountScope, taskId: String): AiUploadTaskLoadResult =
        mutex.withLock {
            val record = records[scope.key() to taskId]
            if (record == null) AiUploadTaskLoadResult.Missing else AiUploadTaskLoadResult.Found(record)
        }

    override suspend fun list(scope: AiAccountScope): AiUploadTaskListResult =
        mutex.withLock {
            AiUploadTaskListResult.Loaded(
                records.filterKeys { it.first == scope.key() }.values.toList(),
            )
        }

    override suspend fun delete(scope: AiAccountScope, taskId: String) {
        mutex.withLock { records.remove(scope.key() to taskId) }
    }
}
