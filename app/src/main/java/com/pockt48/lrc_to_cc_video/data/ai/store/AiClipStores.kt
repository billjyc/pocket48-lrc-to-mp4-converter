package com.pockt48.lrc_to_cc_video.data.ai.store

import com.pockt48.lrc_to_cc_video.data.settings.toFlags
import com.pockt48.lrc_to_cc_video.data.settings.toTextFormat
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewLoad
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 审核记录与高光片段导出队列的 JSON 编解码（严格字段，损坏即视为不可读）。 */
internal object AiClipCodec {
    private const val REVIEW_VERSION = 1
    private const val QUEUE_VERSION = 1

    fun encodeReviews(
        jobId: String,
        source: AiSourceIdentity,
        reviews: List<AiHighlightReview>,
        danmaku: AiDanmaku.Inline? = null,
    ): String {
        val array = JSONArray()
        reviews.forEach { review ->
            array.put(JSONObject().apply {
                put("highlight_id", review.highlightId)
                put("original_start_ms", review.original.startMs)
                put("original_end_ms", review.original.endMs)
                review.edited?.let {
                    put("edited_start_ms", it.startMs)
                    put("edited_end_ms", it.endMs)
                }
                put("status", review.status.wire)
                put("source_result_version", review.sourceResultVersion)
                put("updated_at_ms", review.updatedAtMs)
                if (review.reviewVersion > 0) put("review_version", review.reviewVersion)
                if (review.baseResultVersion > 0) put("base_result_version", review.baseResultVersion)
                if (review.pendingSync) put("pending_sync", true)
                review.pendingRequestId?.let { put("pending_request_id", it) }
            })
        }
        return JSONObject().apply {
            put("version", REVIEW_VERSION)
            put("job_id", jobId)
            put("source_id", source.sourceId)
            put("source_fingerprint", source.sourceFingerprint)
            put("duration_ms", source.durationMs)
            put("reviews", array)
            danmaku?.let { inline ->
                put("danmaku", JSONObject().apply {
                    put("offset_ms", inline.offsetMs)
                    put("items", JSONArray().apply {
                        inline.items.forEach { item ->
                            put(JSONObject().apply {
                                put("id", item.id)
                                put("time_ms", item.timeMs)
                                put("nickname", item.nickname)
                                put("text", item.text)
                            })
                        }
                    })
                })
            }
        }.toString()
    }

    fun decodeReviews(
        jobId: String,
        raw: String,
    ): Pair<AiSourceIdentity, Pair<List<AiHighlightReview>, AiDanmaku.Inline?>> {
        val root = JSONObject(raw)
        check(root.getInt("version") == REVIEW_VERSION) { "版本不匹配" }
        check(root.getString("job_id") == jobId) { "任务不匹配" }
        val source = AiSourceIdentity(
            sourceId = root.getString("source_id"),
            sourceFingerprint = root.getString("source_fingerprint"),
            durationMs = root.getLong("duration_ms"),
        )
        val records = root.getJSONArray("reviews")
        val reviews = List(records.length()) { index ->
            val item = records.getJSONObject(index)
            val edited = if (item.has("edited_start_ms") && item.has("edited_end_ms")) {
                AiTimeRange(item.getLong("edited_start_ms"), item.getLong("edited_end_ms"))
            } else {
                check(!item.has("edited_start_ms") && !item.has("edited_end_ms")) { "编辑区间不完整" }
                null
            }
            AiHighlightReview(
                highlightId = item.getString("highlight_id"),
                original = AiTimeRange(item.getLong("original_start_ms"), item.getLong("original_end_ms")),
                edited = edited,
                status = AiReviewStatus.fromWire(item.getString("status")) ?: error("未知审核状态"),
                sourceResultVersion = item.getLong("source_result_version"),
                updatedAtMs = item.getLong("updated_at_ms"),
                reviewVersion = item.optLong("review_version", 0L),
                baseResultVersion = item.optLong("base_result_version", 0L),
                pendingSync = item.optBoolean("pending_sync", false),
                pendingRequestId = item.optString("pending_request_id")
                    .takeIf { item.has("pending_request_id") && it.isNotBlank() },
            )
        }
        val danmaku = root.optJSONObject("danmaku")?.let { inline ->
            val items = inline.getJSONArray("items")
            AiDanmaku.Inline(
                offsetMs = inline.getLong("offset_ms"),
                items = List(items.length()) { index ->
                    val item = items.getJSONObject(index)
                    AiDanmakuItem(
                        id = item.getString("id"),
                        timeMs = item.getLong("time_ms"),
                        nickname = item.getString("nickname"),
                        text = item.getString("text"),
                    )
                },
            )
        }
        return source to (reviews to danmaku)
    }

    fun encodeQueue(queue: AiClipExportQueue): String {
        val items = JSONArray()
        queue.items.forEach { item ->
            items.put(JSONObject().apply {
                put("clip", encodeClip(item.clip))
                put("status", item.status.wire)
                put("progress", item.progress)
                item.stage?.let { put("stage", it.name) }
                item.message?.let { put("message", it) }
                put("retryable", item.retryable)
                item.exportTaskId?.let { put("export_task_id", it) }
                item.filename?.let { put("filename", it) }
                item.outputUri?.let { put("output_uri", it) }
                put("updated_at_ms", item.updatedAtMs)
            })
        }
        return JSONObject().apply {
            put("version", QUEUE_VERSION)
            put("job_id", queue.jobId)
            put("warning_accepted", queue.warningAccepted)
            put("updated_at_ms", queue.updatedAtMs)
            put("items", items)
        }.toString()
    }

    fun decodeQueue(jobId: String, raw: String): AiClipExportQueue {
        val root = JSONObject(raw)
        check(root.getInt("version") == QUEUE_VERSION) { "版本不匹配" }
        check(root.getString("job_id") == jobId) { "任务不匹配" }
        val records = root.getJSONArray("items")
        val items = List(records.length()) { index ->
            val item = records.getJSONObject(index)
            AiClipExportItem(
                clip = decodeClip(item.getJSONObject("clip")),
                status = AiClipExportStatus.fromWire(item.getString("status")) ?: error("未知导出状态"),
                progress = item.optInt("progress", 0),
                stage = item.optString("stage").takeIf { it.isNotBlank() }?.let { name ->
                    ExportStage.entries.firstOrNull { it.name == name } ?: error("未知导出阶段")
                },
                message = item.optString("message").takeIf { item.has("message") && it.isNotBlank() },
                retryable = item.optBoolean("retryable", true),
                exportTaskId = item.optString("export_task_id").takeIf { item.has("export_task_id") && it.isNotBlank() },
                filename = item.optString("filename").takeIf { item.has("filename") && it.isNotBlank() },
                outputUri = item.optString("output_uri").takeIf { item.has("output_uri") && it.isNotBlank() },
                updatedAtMs = item.optLong("updated_at_ms", 0L),
            )
        }
        return AiClipExportQueue(
            jobId = jobId,
            warningAccepted = root.optBoolean("warning_accepted", false),
            items = items,
            updatedAtMs = root.optLong("updated_at_ms", 0L),
        )
    }

    private fun encodeClip(clip: AiClipSnapshot): JSONObject = JSONObject().apply {
        put("clip_id", clip.clipId)
        put("job_id", clip.jobId)
        put("highlight_id", clip.highlightId)
        put("title", clip.title)
        put("category", clip.category)
        put("score", clip.score)
        put("reason", clip.reason)
        clip.evidenceExcerpt?.let { put("evidence_excerpt", it) }
        put("source", JSONObject().apply {
            put("source_id", clip.source.sourceId)
            put("source_fingerprint", clip.source.sourceFingerprint)
            put("duration_ms", clip.source.durationMs)
        })
        put("asset_id", clip.assetId)
        put("source_name", clip.sourceName)
        put("range", encodeRange(clip.range))
        put("original", encodeRange(clip.original))
        put("edited", clip.edited)
        put("source_result_version", clip.sourceResultVersion)
        put("danmaku", JSONObject().apply {
            put("offset_ms", clip.danmaku.offsetMs)
            put("items", JSONArray().apply {
                clip.danmaku.items.forEach { item ->
                    put(JSONObject().apply {
                        put("id", item.id)
                        put("time_ms", item.timeMs)
                        put("nickname", item.nickname)
                        put("text", item.text)
                    })
                }
            })
        })
        put("style", encodeStyle(clip.style))
        put("frame_rate_fps", clip.frameRateFps)
        put("mode", clip.mode.name)
        put("output_folder", clip.outputFolder)
        put("created_at_ms", clip.createdAtMs)
    }

    private fun decodeClip(record: JSONObject): AiClipSnapshot {
        val source = record.getJSONObject("source")
        val danmakuJson = record.getJSONObject("danmaku")
        val itemsJson = danmakuJson.getJSONArray("items")
        val danmaku = AiClipDanmaku(
            offsetMs = danmakuJson.getLong("offset_ms"),
            items = List(itemsJson.length()) { index ->
                val item = itemsJson.getJSONObject(index)
                AiDanmakuItem(
                    id = item.getString("id"),
                    timeMs = item.getLong("time_ms"),
                    nickname = item.getString("nickname"),
                    text = item.getString("text"),
                )
            },
        )
        return AiClipSnapshot(
            clipId = record.getString("clip_id"),
            jobId = record.getString("job_id"),
            highlightId = record.getString("highlight_id"),
            title = record.getString("title"),
            category = record.getString("category"),
            score = record.getInt("score"),
            reason = record.getString("reason"),
            evidenceExcerpt = record.optString("evidence_excerpt").takeIf { record.has("evidence_excerpt") },
            source = AiSourceIdentity(
                sourceId = source.getString("source_id"),
                sourceFingerprint = source.getString("source_fingerprint"),
                durationMs = source.getLong("duration_ms"),
            ),
            assetId = record.getString("asset_id"),
            sourceName = record.getString("source_name"),
            range = decodeRange(record.getJSONObject("range")),
            original = decodeRange(record.getJSONObject("original")),
            edited = record.getBoolean("edited"),
            sourceResultVersion = record.getLong("source_result_version"),
            danmaku = danmaku,
            style = decodeStyle(record.getJSONObject("style")),
            frameRateFps = record.getInt("frame_rate_fps"),
            mode = ExportMode.entries.firstOrNull { it.name == record.getString("mode") } ?: error("未知导出模式"),
            outputFolder = record.getString("output_folder"),
            createdAtMs = record.getLong("created_at_ms"),
        )
    }

    private fun encodeRange(range: AiTimeRange) = JSONObject().apply {
        put("start_ms", range.startMs)
        put("end_ms", range.endMs)
    }

    private fun decodeRange(record: JSONObject) = AiTimeRange(record.getLong("start_ms"), record.getLong("end_ms"))

    private fun encodeStyle(style: VideoStyle): JSONObject = JSONObject().apply {
        put("size", style.size.storageKey)
        put("background", style.background)
        put("font", style.font)
        put("family", style.typeface.name)
        put("nickname", style.nickname)
        put("body", style.bodyColor)
        put("nickname_format", style.text.nicknameFormat.toFlags())
        put("message_format", style.text.messageFormat.toFlags())
        put("row", style.row)
        put("visible", style.visible)
        put("animation", style.animationMs)
        put("offset", style.offsetMs)
        put("duration", style.durationMs)
        put("solid_region", encodeRect(style.solidRegion))
        put("video_region", encodeRect(style.videoRegion))
        put("video_fit", style.videoFitMode.name)
        put("video_audio", style.videoKeepAudio)
        style.customBackground?.let { background ->
            put("custom_background", JSONObject().apply {
                put("image_id", background.image.id)
                put("image_width", background.image.width)
                put("image_height", background.image.height)
                put("region", encodeRect(background.region))
                background.name?.let { put("name", it) }
            })
        }
    }

    private fun decodeStyle(record: JSONObject): VideoStyle {
        val size: VideoFrameSize = requireNotNull(VideoFrameSize.restore(record.getString("size"), null)) {
            "未知画布尺寸"
        }
        val family = CommentFont.entries.firstOrNull { it.name == record.optString("family") }
            ?: CommentFont.SansSerif
        val custom = record.optJSONObject("custom_background")?.let { picture ->
            val image = BackgroundImage(picture.getString("image_id"), picture.getInt("image_width"), picture.getInt("image_height"))
            CustomBackground(image, decodeRect(picture.getJSONObject("region")), picture.optString("name").takeIf { picture.has("name") })
        }
        return VideoStyle(
            size = size,
            background = record.getInt("background"),
            text = DanmuTextStyle(
                fontSizePx = record.getInt("font"),
                family = family,
                nicknameColor = record.getInt("nickname"),
                messageColor = record.getInt("body"),
                nicknameFormat = record.optInt("nickname_format", -1).toTextFormat(TextFormat.NicknameDefault),
                messageFormat = record.optInt("message_format", -1).toTextFormat(TextFormat()),
            ),
            row = record.getInt("row"),
            visible = record.getInt("visible"),
            animationMs = record.getInt("animation"),
            offsetMs = record.getInt("offset"),
            durationMs = record.getInt("duration"),
            customBackground = custom,
            solidRegion = decodeRect(record.getJSONObject("solid_region")),
            videoRegion = decodeRect(record.getJSONObject("video_region")),
            videoFitMode = VideoFitMode.entries.firstOrNull { it.name == record.getString("video_fit") }
                ?: error("未知视频适配模式"),
            videoKeepAudio = record.getBoolean("video_audio"),
        )
    }

    private fun encodeRect(rect: NormalizedRect) = JSONObject().apply {
        put("left", rect.left.toDouble())
        put("top", rect.top.toDouble())
        put("right", rect.right.toDouble())
        put("bottom", rect.bottom.toDouble())
    }

    private fun decodeRect(record: JSONObject) = NormalizedRect(
        record.getDouble("left").toFloat(),
        record.getDouble("top").toFloat(),
        record.getDouble("right").toFloat(),
        record.getDouble("bottom").toFloat(),
    )
}

internal class FileAiHighlightReviewStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher,
) : AiHighlightReviewStore {
    /** 串行化磁盘写入，并按调用序号阻止较早发起的旧快照覆盖较新审核文件。 */
    private val writeMutex = Mutex()
    private val writeSequence = AtomicLong(0)
    private val lastWrittenSequence = ConcurrentHashMap<String, Long>()

    override suspend fun load(scope: AiAccountScope, jobId: String): AiHighlightReviewLoad = withContext(ioDispatcher) {
        val file = fileFor(scope, jobId)
        if (!file.exists()) return@withContext AiHighlightReviewLoad.Missing
        try {
            val raw = file.readText(Charsets.UTF_8)
            val (source, content) = AiClipCodec.decodeReviews(jobId, raw)
            AiHighlightReviewLoad.Found(source, content.first, content.second)
        } catch (_: Exception) {
            AiHighlightReviewLoad.Unreadable
        }
    }

    override suspend fun save(
        scope: AiAccountScope,
        jobId: String,
        source: AiSourceIdentity,
        reviews: List<AiHighlightReview>,
        danmaku: AiDanmaku.Inline?,
    ) {
        val file = fileFor(scope, jobId)
        val token = writeSequence.incrementAndGet()
        withContext(ioDispatcher) {
            writeMutex.withLock {
                val key = file.absolutePath
                val previous = lastWrittenSequence[key] ?: 0L
                if (token < previous) return@withLock
                val bytes = AiClipCodec.encodeReviews(jobId, source, reviews, danmaku).toByteArray(Charsets.UTF_8)
                try {
                    writeAtomic(file, bytes)
                    lastWrittenSequence[key] = token
                } catch (error: IOException) {
                    throw IllegalStateException("无法保存审核记录", error)
                }
            }
        }
    }

    private fun fileFor(scope: AiAccountScope, jobId: String): File =
        File(File(rootDirectory, sha256Hex(scope.key())), "${sha256Hex(jobId)}.json")
}

internal class FileAiClipQueueStore(
    private val rootDirectory: File,
    private val ioDispatcher: CoroutineDispatcher,
) : AiClipQueueStore {
    override suspend fun load(scope: AiAccountScope, jobId: String): AiClipQueueLoad = withContext(ioDispatcher) {
        val file = fileFor(scope, jobId)
        if (!file.exists()) return@withContext AiClipQueueLoad.Missing
        try {
            val raw = file.readText(Charsets.UTF_8)
            AiClipQueueLoad.Found(AiClipCodec.decodeQueue(jobId, raw))
        } catch (_: Exception) {
            AiClipQueueLoad.Unreadable
        }
    }

    override suspend fun save(scope: AiAccountScope, queue: AiClipExportQueue) {
        withContext(ioDispatcher) {
            val bytes = AiClipCodec.encodeQueue(queue).toByteArray(Charsets.UTF_8)
            try {
                val file = fileFor(scope, queue.jobId)
                file.parentFile?.takeIf { !it.isDirectory }?.mkdirs()
                writeAtomic(file, bytes)
            } catch (error: IOException) {
                throw IllegalStateException("无法保存导出队列", error)
            }
        }
    }

    override suspend fun listReadOnly(scope: AiAccountScope): com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueListResult =
        withContext(ioDispatcher) {
            val dir = File(rootDirectory, sha256Hex(scope.key()))
            if (!dir.exists()) return@withContext com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueListResult()
            if (!dir.isDirectory) {
                return@withContext com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueListResult(
                    unreadable = listOf("片段导出目录不可读"),
                )
            }
            val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
                ?: return@withContext com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueListResult(
                    unreadable = listOf("无法列出片段导出目录"),
                )
            val queues = ArrayList<AiClipExportQueue>(files.size)
            val errors = ArrayList<String>()
            for (file in files) {
                try {
                    val raw = file.readText(Charsets.UTF_8)
                    val jobId = org.json.JSONObject(raw).optString("job_id").takeIf { it.isNotBlank() }
                        ?: error("缺少 job_id")
                    queues += AiClipCodec.decodeQueue(jobId, raw)
                } catch (_: Exception) {
                    errors += "片段导出队列损坏"
                }
            }
            com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueListResult(queues, errors)
        }

    private fun fileFor(scope: AiAccountScope, jobId: String): File =
        File(File(rootDirectory, sha256Hex(scope.key())), "${sha256Hex(jobId)}.json")
}
