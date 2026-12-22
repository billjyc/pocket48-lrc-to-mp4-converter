package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class ProjectExportQueueReadResult(
    val records: List<ProjectExportQueueRecord>,
    val errors: List<String> = emptyList(),
)

/** UE-07 批量分别导出队列持久化：按项目保存最近一批，进程重启后可恢复状态与失败重试。 */
internal interface ProjectExportQueueStore {
    suspend fun load(projectId: String?): ProjectExportQueueRecord?
    suspend fun save(record: ProjectExportQueueRecord)
    suspend fun clear(projectId: String?)

    /** D3-02 只读枚举全部项目最近队列；不调用 restore、不切换当前执行/编辑项目。 */
    suspend fun readAll(): ProjectExportQueueReadResult = ProjectExportQueueReadResult(emptyList())
}

internal class FileProjectExportQueueStore(
    private val rootDirectory: File,
) : ProjectExportQueueStore {
    constructor(@ApplicationContext context: Context) : this(
        File(context.noBackupFilesDir, "project-exports"),
    )

    private val mutex = Mutex()

    override suspend fun load(projectId: String?): ProjectExportQueueRecord? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = AtomicFile(fileFor(projectId))
            val raw = try {
                file.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (error: FileNotFoundException) {
                return@withLock null
            } catch (error: Exception) {
                Log.w(TAG, "Could not read project export queue", error)
                return@withLock null
            }
            ProjectExportQueueCodec.decode(raw)
        }
    }

    override suspend fun save(record: ProjectExportQueueRecord) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!rootDirectory.isDirectory && !rootDirectory.mkdirs() && !rootDirectory.isDirectory) {
                throw IllegalStateException("无法创建导出队列目录")
            }
            val bytes = ProjectExportQueueCodec.encode(record).toByteArray(Charsets.UTF_8)
            val target = AtomicFile(fileFor(record.spec.projectId))
            val stream = target.startWrite()
            try {
                stream.write(bytes)
                target.finishWrite(stream)
            } catch (error: Throwable) {
                target.failWrite(stream)
                throw error
            }
        }
    }

    override suspend fun clear(projectId: String?) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                try {
                    AtomicFile(fileFor(projectId)).delete()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not clear project export queue", error)
                }
            }
        }
    }

    override suspend fun readAll(): ProjectExportQueueReadResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!rootDirectory.exists()) return@withLock ProjectExportQueueReadResult(emptyList())
            if (!rootDirectory.isDirectory) {
                return@withLock ProjectExportQueueReadResult(emptyList(), listOf("队列目录不可读"))
            }
            val files = rootDirectory.listFiles { file -> file.isFile && file.name.endsWith(".json") }
                ?: return@withLock ProjectExportQueueReadResult(emptyList(), listOf("无法列出队列目录"))
            val records = ArrayList<ProjectExportQueueRecord>(files.size)
            val errors = ArrayList<String>()
            for (file in files) {
                try {
                    val raw = AtomicFile(file).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val decoded = ProjectExportQueueCodec.decode(raw)
                    if (decoded == null) errors += "项目队列记录损坏" else records += decoded
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not read project export queue ${file.name}", error)
                    errors += "项目队列记录损坏"
                }
            }
            ProjectExportQueueReadResult(records, errors)
        }
    }

    private fun fileFor(projectId: String?): File {
        val safe = projectId?.takeIf { it.isNotBlank() }?.replace(Regex("[^A-Za-z0-9._-]"), "_") ?: "default"
        return File(rootDirectory, "$safe.json")
    }

    private companion object {
        const val TAG = "ProjectExportQueueStore"
    }
}

internal class InMemoryProjectExportQueueStore(
    initial: ProjectExportQueueRecord? = null,
) : ProjectExportQueueStore {
    private val records = mutableMapOf<String?, ProjectExportQueueRecord>()
    private val mutex = Mutex()

    init {
        initial?.let { records[it.spec.projectId] = it }
    }

    override suspend fun load(projectId: String?): ProjectExportQueueRecord? = mutex.withLock { records[projectId] }

    override suspend fun save(record: ProjectExportQueueRecord) {
        mutex.withLock { records[record.spec.projectId] = record }
    }

    override suspend fun clear(projectId: String?) {
        mutex.withLock { records.remove(projectId) }
    }

    override suspend fun readAll(): ProjectExportQueueReadResult = mutex.withLock {
        ProjectExportQueueReadResult(records.values.toList())
    }
}
