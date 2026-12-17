package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisGuard
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiReanalysisGuardStore
import java.io.File
import java.io.IOException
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
 * 跨页面退出与进程重建保持未确认操作身份；损坏记录按缺失处理但不会主动放行新请求之外的操作。
 */
internal class FileAiReanalysisGuardStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AiReanalysisGuardStore {
    private val mutex = Mutex()

    override suspend fun load(scope: AiAccountScope, jobId: String): AiReanalysisGuard? = withContext(ioDispatcher) {
        val file = fileFor(scope, jobId)
        if (!file.isFile) return@withContext null
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (error: IOException) {
            return@withContext null
        }
        decode(text, jobId)
    }

    override suspend fun save(scope: AiAccountScope, guard: AiReanalysisGuard) {
        val encoded = encode(guard).toByteArray(Charsets.UTF_8)
        val file = fileFor(scope, guard.jobId)
        withContext(ioDispatcher) {
            mutex.withLock {
                file.parentFile?.mkdirs()
                val temp = File(file.parentFile, "${file.name}.${UUID.randomUUID()}.tmp")
                try {
                    temp.writeBytes(encoded)
                    if (file.exists()) file.delete()
                    if (!temp.renameTo(file)) {
                        temp.delete()
                        file.writeBytes(encoded)
                    }
                } catch (error: IOException) {
                    temp.delete()
                    throw error
                }
            }
        }
    }

    override suspend fun clear(scope: AiAccountScope, jobId: String) {
        withContext(ioDispatcher) {
            mutex.withLock {
                val file = fileFor(scope, jobId)
                if (file.exists()) file.delete()
            }
        }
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
        val reasonCode = obj.optString("reason_code", "unknown")
        val uncertain = obj.optBoolean("uncertain", true)
        val baseResultVersion = obj.getLong("base_result_version")
        val budget = AiReviewBudget.fromWire(obj.getString("review_budget")) ?: AiReviewBudget.Standard
        val prefer = decodeCategories(obj.optJSONArray("prefer"))
        val avoid = decodeCategories(obj.optJSONArray("avoid"))
        val danmakuMode = obj.optString("danmaku_mode", "none")
        val allowPaidScan = obj.optBoolean("allow_paid_scan", false)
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

    private fun decodeCategories(array: JSONArray?): List<AiHighlightCategory> {
        if (array == null) return emptyList()
        val result = ArrayList<AiHighlightCategory>(array.length())
        for (i in 0 until array.length()) {
            val category = AiHighlightCategory.fromWire(array.optString(i)) ?: continue
            if (category !in result) result += category
        }
        return result
    }
}

internal class InMemoryAiReanalysisGuardStore : AiReanalysisGuardStore {
    private val mutex = Mutex()
    private val records = HashMap<Pair<String, String>, AiReanalysisGuard>()

    override suspend fun load(scope: AiAccountScope, jobId: String): AiReanalysisGuard? = mutex.withLock {
        records[scope.key() to jobId]
    }

    override suspend fun save(scope: AiAccountScope, guard: AiReanalysisGuard) {
        mutex.withLock { records[scope.key() to guard.jobId] = guard }
    }

    override suspend fun clear(scope: AiAccountScope, jobId: String) {
        mutex.withLock { records.remove(scope.key() to jobId) }
    }
}
