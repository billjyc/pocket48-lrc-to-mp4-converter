package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisGuard
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiReanalysisGuardStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiReanalysisGuardUnreadableException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * 文件实现的重新推荐保护记录存储：按「服务地址 + 账号」哈希分目录，
 * 跨页面退出与进程重建保持未确认操作身份。记录损坏或不可读时 [load] 抛出
 * [AiReanalysisGuardUnreadableException]（fail-closed），文件保持原样；写入使用临时文件
 * 加原子替换，崩溃不会丢失旧记录。
 */
internal class FileAiReanalysisGuardStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiReanalysisGuardStore {
    private val mutex = Mutex()

    override suspend fun load(scope: AiAccountScope, jobId: String): AiReanalysisGuard? = withContext(ioDispatcher) {
        mutex.withLock { readLocked(fileFor(scope, jobId), jobId) }
    }

    override suspend fun save(scope: AiAccountScope, guard: AiReanalysisGuard) {
        val encoded = encode(guard).toByteArray(Charsets.UTF_8)
        val file = fileFor(scope, guard.jobId)
        withContext(ioDispatcher) {
            mutex.withLock {
                val parent = file.parentFile ?: throw IOException("Guard directory unavailable")
                if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                    throw IOException("Could not create guard directory")
                }
                val temp = File(parent, "${file.name}.${UUID.randomUUID()}.tmp")
                try {
                    FileOutputStream(temp).use { output ->
                        output.write(encoded)
                        output.flush()
                        output.fd.sync()
                    }
                    try {
                        Files.move(
                            temp.toPath(),
                            file.toPath(),
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING,
                        )
                    } catch (error: AtomicMoveNotSupportedException) {
                        throw IOException("Atomic replace is not supported for guard file", error)
                    }
                } catch (error: IOException) {
                    temp.delete()
                    throw error
                }
            }
        }
    }

    override suspend fun clearIfOperation(scope: AiAccountScope, jobId: String, operationId: String): Boolean =
        withContext(ioDispatcher) {
            mutex.withLock {
                val file = fileFor(scope, jobId)
                // 记录不可读时不删除：无法确认操作 ID，保持保护。
                val current = readLocked(file, jobId) ?: return@withLock false
                if (current.operationId != operationId) return@withLock false
                if (!file.delete() && file.exists()) throw IOException("Could not delete guard file")
                true
            }
        }

    private fun readLocked(file: File, jobId: String): AiReanalysisGuard? {
        if (!file.exists()) return null
        if (!file.isFile) throw AiReanalysisGuardUnreadableException("Guard path is not a file")
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            throw AiReanalysisGuardUnreadableException("Could not read guard file", error)
        }
        return decode(text, jobId)
            ?: throw AiReanalysisGuardUnreadableException("Guard file is corrupt")
    }

    private fun fileFor(scope: AiAccountScope, jobId: String): File =
        File(File(rootDirectory, sha256Hex(scope.key())), "${sha256Hex(jobId)}.json")

    private fun encode(guard: AiReanalysisGuard): String {
        val request = guard.request
        val preferences = request.preferences
        val danmakuMode = when (request.danmaku) {
            is AiDanmaku.Reuse -> "reuse"
            is AiDanmaku.None -> "none"
            is AiDanmaku.Inline -> "none"
        }
        return JSONObject()
            .put("job_id", guard.jobId)
            .put("operation_id", guard.operationId)
            .put("reason_code", guard.reasonCode)
            .put("uncertain", guard.uncertain)
            .put("base_result_version", request.baseResultVersion)
            .put("review_budget", preferences.reviewBudget.wireValue)
            .put("prefer", JSONArray(preferences.prefer.map { it.wireValue }))
            .put("avoid", JSONArray(preferences.avoid.map { it.wireValue }))
            .put("danmaku_mode", danmakuMode)
            .put("allow_paid_scan", request.allowPaidScan)
            .toString()
    }

    private fun decode(text: String, expectedJobId: String): AiReanalysisGuard? = try {
        val obj = JSONObject(text)
        val jobId = obj.getString("job_id")
        if (jobId != expectedJobId) return null
        val operationId = obj.getString("operation_id")
        val reasonCode = obj.getString("reason_code")
        val uncertain = obj.getBoolean("uncertain")
        val baseResultVersion = obj.getLong("base_result_version")
        val budget = AiReviewBudget.fromWire(obj.getString("review_budget")) ?: return null
        val prefer = decodeCategories(obj.getJSONArray("prefer")) ?: return null
        val avoid = decodeCategories(obj.getJSONArray("avoid")) ?: return null
        val danmakuMode = obj.getString("danmaku_mode")
        val allowPaidScan = obj.getBoolean("allow_paid_scan")
        val danmaku = when (danmakuMode) {
            "reuse" -> AiDanmaku.Reuse
            "none" -> AiDanmaku.None
            else -> return null
        }
        AiReanalysisGuard(
            jobId = jobId,
            operationId = operationId,
            request = AiReanalysisRequest(
                baseResultVersion = baseResultVersion,
                preferences = AiPreferences(reviewBudget = budget, prefer = prefer, avoid = avoid),
                danmaku = danmaku,
                allowPaidScan = allowPaidScan,
            ),
            reasonCode = reasonCode,
            uncertain = uncertain,
        )
    } catch (error: JSONException) {
        null
    } catch (error: IllegalArgumentException) {
        null
    }

    private fun decodeCategories(array: JSONArray): List<AiHighlightCategory>? {
        val result = ArrayList<AiHighlightCategory>(array.length())
        for (i in 0 until array.length()) {
            val category = AiHighlightCategory.fromWire(array.getString(i)) ?: return null
            if (category !in result) result += category
        }
        return result
    }
}

internal open class InMemoryAiReanalysisGuardStore : AiReanalysisGuardStore {
    private val mutex = Mutex()
    private val records = HashMap<Pair<String, String>, AiReanalysisGuard>()

    override suspend fun load(scope: AiAccountScope, jobId: String): AiReanalysisGuard? = mutex.withLock {
        records[scope.key() to jobId]
    }

    override suspend fun save(scope: AiAccountScope, guard: AiReanalysisGuard) {
        mutex.withLock { records[scope.key() to guard.jobId] = guard }
    }

    override suspend fun clearIfOperation(scope: AiAccountScope, jobId: String, operationId: String): Boolean =
        mutex.withLock {
            val key = scope.key() to jobId
            if (records[key]?.operationId == operationId) {
                records.remove(key)
                true
            } else {
                false
            }
        }
}
