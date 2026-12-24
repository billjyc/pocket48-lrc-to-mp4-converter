package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProjectBinding
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * 按「规范化服务地址 + 账号」分目录保存项目绑定。
 * 每条记录以本地 taskId（未获得时用 operationId）为文件键；不保存令牌或签名地址。
 */
internal class FileAiProjectBindingStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiProjectBindingStore {
    private val mutex = Mutex()
    private val revisions = MutableStateFlow(0L)
    override val changes: Flow<Unit> = revisions.drop(1).map { }

    override suspend fun save(scope: AiAccountScope, binding: AiProjectBinding) {
        withContext(ioDispatcher) {
            mutex.withLock {
                val dir = scopeDirectory(scope)
                if (!dir.isDirectory && !dir.mkdirs()) throw IOException("无法创建项目绑定目录")
                val target = fileFor(dir, binding.taskId ?: "op:${binding.operationId}")
                writeAtomic(target, encode(binding))
                // 任务 ID 到达后合并旧的待确认记录，避免同一操作留下两条文件。
                if (binding.taskId != null) {
                    readAll(dir).filter {
                        it.binding.taskId == null && it.binding.operationId == binding.operationId
                    }.forEach { pending ->
                        if (pending.file != target && pending.file.exists() && !pending.file.delete()) {
                            throw IOException("无法清理待确认绑定记录")
                        }
                    }
                }
                revisions.value = revisions.value + 1L
            }
        }
    }

    override suspend fun loadByTask(scope: AiAccountScope, taskId: String): AiProjectBinding? =
        withContext(ioDispatcher) {
            mutex.withLock {
                val dir = scopeDirectory(scope)
                val direct = readFile(fileFor(dir, taskId), taskId = taskId)
                if (direct != null) return@withLock direct
                readAll(dir).firstOrNull { it.binding.taskId == taskId }?.binding
            }
        }

    override suspend fun loadByOperation(scope: AiAccountScope, operationId: String): AiProjectBinding? =
        withContext(ioDispatcher) {
            mutex.withLock {
                val dir = scopeDirectory(scope)
                readAll(dir).firstOrNull { it.binding.operationId == operationId }?.binding
            }
        }

    override suspend fun loadByJob(scope: AiAccountScope, jobId: String): AiProjectBinding? =
        withContext(ioDispatcher) {
            mutex.withLock {
                readAll(scopeDirectory(scope)).firstOrNull { it.binding.jobId == jobId }?.binding
            }
        }

    override suspend fun loadByLive(scope: AiAccountScope, liveId: String): AiProjectBinding? =
        withContext(ioDispatcher) {
            mutex.withLock {
                readAll(scopeDirectory(scope))
                    .map { it.binding }
                    .filter { it.liveId == liveId && it.jobId != null }
                    .maxByOrNull { it.updatedAtMs }
            }
        }

    override suspend fun listPending(scope: AiAccountScope): List<AiProjectBinding> =
        withContext(ioDispatcher) {
            mutex.withLock {
                readAll(scopeDirectory(scope))
                    .map { it.binding }
                    .filter { it.taskId == null }
                    .sortedByDescending { it.updatedAtMs }
            }
        }

    override suspend fun updateJob(
        scope: AiAccountScope,
        taskId: String,
        jobId: String,
        updatedAtMs: Long,
    ): AiProjectBinding? = withContext(ioDispatcher) {
        mutex.withLock {
            val dir = scopeDirectory(scope)
            val current = readFile(fileFor(dir, taskId), taskId = taskId) ?: return@withLock null
            val updated = current.copy(jobId = jobId, updatedAtMs = updatedAtMs)
            writeAtomic(fileFor(dir, taskId), encode(updated))
            revisions.value = revisions.value + 1L
            updated
        }
    }

    override suspend fun updateResult(
        scope: AiAccountScope,
        jobId: String,
        resultVersion: Long,
        reviewRef: String?,
        updatedAtMs: Long,
    ): AiProjectBinding? = withContext(ioDispatcher) {
        mutex.withLock {
            val dir = scopeDirectory(scope)
            val found = readAll(dir).firstOrNull { it.binding.jobId == jobId } ?: return@withLock null
            val updated = found.binding.copy(
                resultVersion = maxOf(found.binding.resultVersion ?: 0L, resultVersion),
                reviewRef = reviewRef ?: found.binding.reviewRef,
                updatedAtMs = updatedAtMs,
            )
            writeAtomic(found.file, encode(updated))
            revisions.value = revisions.value + 1L
            updated
        }
    }

    override suspend fun deleteByTask(scope: AiAccountScope, taskId: String) {
        withContext(ioDispatcher) {
            mutex.withLock {
                val dir = scopeDirectory(scope)
                val file = fileFor(dir, taskId)
                if (file.exists() && !file.delete()) throw IOException("绑定记录删除失败")
                readAll(dir).filter { it.binding.taskId == taskId }
                    .forEach { if (it.file.exists() && !it.file.delete()) throw IOException("绑定记录删除失败") }
                revisions.value = revisions.value + 1L
            }
        }
    }

    private fun scopeDirectory(scope: AiAccountScope): File =
        File(rootDirectory, sha256Hex(scope.key()))

    private fun fileFor(dir: File, key: String): File = File(dir, "${sha256Hex(key)}.json")

    override suspend fun listReadOnly(scope: AiAccountScope): com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingListResult =
        withContext(ioDispatcher) {
            mutex.withLock {
                val dir = scopeDirectory(scope)
                if (!dir.exists()) {
                    return@withLock com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingListResult()
                }
                if (!dir.isDirectory) {
                    return@withLock com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingListResult(
                        unreadable = listOf("绑定目录不可读"),
                    )
                }
                val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
                    ?: return@withLock com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingListResult(
                        unreadable = listOf("无法列出绑定目录"),
                    )
                val bindings = ArrayList<AiProjectBinding>(files.size)
                val errors = ArrayList<String>()
                for (file in files) {
                    val parsed = readFile(file, taskId = null)
                    if (parsed == null) errors += "绑定记录损坏" else bindings += parsed
                }
                com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingListResult(bindings, errors)
            }
        }

    private data class Stored(val file: File, val binding: AiProjectBinding)

    private fun readAll(dir: File): List<Stored> {
        if (!dir.exists()) return emptyList()
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            .orEmpty()
            .mapNotNull { file -> readFile(file, taskId = null)?.let { Stored(file, it) } }
    }

    private fun readFile(file: File, taskId: String?): AiProjectBinding? {
        if (!file.isFile) return null
        return try {
            decode(file.readText(Charsets.UTF_8)).takeIf { taskId == null || it.taskId == taskId }
        } catch (_: Exception) {
            null
        }
    }

    private fun encode(binding: AiProjectBinding): ByteArray = JSONObject().apply {
        put("version", 1)
        put("operation_id", binding.operationId)
        put("project_id", binding.projectId)
        put("asset_id", binding.assetId)
        put("fingerprint", binding.fingerprint)
        binding.taskId?.let { put("task_id", it) }
        binding.jobId?.let { put("job_id", it) }
        binding.resultVersion?.let { put("result_version", it) }
        binding.reviewRef?.let { put("review_ref", it) }
        binding.liveId?.let { put("live_id", it) }
        put("updated_at_ms", binding.updatedAtMs)
    }.toString().toByteArray(Charsets.UTF_8)

    private fun decode(raw: String): AiProjectBinding {
        val json = JSONObject(raw)
        check(json.getInt("version") == 1) { "版本不匹配" }
        return AiProjectBinding(
            operationId = json.getString("operation_id"),
            projectId = json.getString("project_id"),
            assetId = json.getString("asset_id"),
            fingerprint = json.getString("fingerprint"),
            taskId = json.optString("task_id").takeIf { it.isNotBlank() },
            jobId = json.optString("job_id").takeIf { it.isNotBlank() },
            resultVersion = if (json.has("result_version")) json.getLong("result_version") else null,
            reviewRef = json.optString("review_ref").takeIf { it.isNotBlank() },
            liveId = json.optString("live_id").takeIf { it.isNotBlank() },
            updatedAtMs = json.optLong("updated_at_ms", 0L),
        )
    }
}

/** 进程内实现，供单元测试与默认参数使用；严格按账号 scope 隔离。 */
internal class InMemoryAiProjectBindingStore : AiProjectBindingStore {
    private val mutex = Mutex()
    private val records = LinkedHashMap<Pair<String, String>, AiProjectBinding>()
    private val revisions = MutableStateFlow(0L)
    override val changes: Flow<Unit> = revisions.drop(1).map { }

    private fun key(scope: AiAccountScope, binding: AiProjectBinding): Pair<String, String> =
        scope.key() to (binding.taskId ?: "op:${binding.operationId}")

    override suspend fun save(scope: AiAccountScope, binding: AiProjectBinding) {
        mutex.withLock {
            if (binding.taskId != null) {
                records.entries.removeAll { (k, v) -> k.first == scope.key() && v.taskId == null && v.operationId == binding.operationId }
            }
            records[key(scope, binding)] = binding
            revisions.value = revisions.value + 1L
        }
    }

    override suspend fun loadByTask(scope: AiAccountScope, taskId: String): AiProjectBinding? =
        mutex.withLock {
            records.filterKeys { it.first == scope.key() }.values.firstOrNull { it.taskId == taskId }
        }

    override suspend fun loadByOperation(scope: AiAccountScope, operationId: String): AiProjectBinding? =
        mutex.withLock {
            records.filterKeys { it.first == scope.key() }.values.firstOrNull { it.operationId == operationId }
        }

    override suspend fun loadByJob(scope: AiAccountScope, jobId: String): AiProjectBinding? =
        mutex.withLock {
            records.filterKeys { it.first == scope.key() }.values.firstOrNull { it.jobId == jobId }
        }

    override suspend fun loadByLive(scope: AiAccountScope, liveId: String): AiProjectBinding? =
        mutex.withLock {
            records.filterKeys { it.first == scope.key() }.values
                .filter { it.liveId == liveId && it.jobId != null }
                .maxByOrNull { it.updatedAtMs }
        }

    override suspend fun listPending(scope: AiAccountScope): List<AiProjectBinding> =
        mutex.withLock {
            records.filterKeys { it.first == scope.key() }.values.filter { it.taskId == null }
        }

    override suspend fun updateJob(scope: AiAccountScope, taskId: String, jobId: String, updatedAtMs: Long): AiProjectBinding? =
        mutex.withLock {
            val entry = records.entries.firstOrNull { it.key.first == scope.key() && it.value.taskId == taskId }
                ?: return@withLock null
            val updated = entry.value.copy(jobId = jobId, updatedAtMs = updatedAtMs)
            records[entry.key] = updated
            revisions.value = revisions.value + 1L
            updated
        }

    override suspend fun updateResult(
        scope: AiAccountScope,
        jobId: String,
        resultVersion: Long,
        reviewRef: String?,
        updatedAtMs: Long,
    ): AiProjectBinding? = mutex.withLock {
        val entry = records.entries.firstOrNull { it.key.first == scope.key() && it.value.jobId == jobId }
            ?: return@withLock null
        val updated = entry.value.copy(
            resultVersion = maxOf(entry.value.resultVersion ?: 0L, resultVersion),
            reviewRef = reviewRef ?: entry.value.reviewRef,
            updatedAtMs = updatedAtMs,
        )
        records[entry.key] = updated
        revisions.value = revisions.value + 1L
        updated
    }

    override suspend fun deleteByTask(scope: AiAccountScope, taskId: String) {
        mutex.withLock {
            val removed = records.entries.removeAll { it.key.first == scope.key() && it.value.taskId == taskId }
            if (removed) revisions.value = revisions.value + 1L
        }
    }

    override suspend fun listReadOnly(scope: AiAccountScope): com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingListResult =
        mutex.withLock {
            com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingListResult(
                bindings = records.filterKeys { it.first == scope.key() }.values.toList(),
            )
        }
}
