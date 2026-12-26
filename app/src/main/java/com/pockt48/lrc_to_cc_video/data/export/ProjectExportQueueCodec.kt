package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatchSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.SpeechCue
import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.json.JSONArray
import org.json.JSONObject

/** 批量分别导出队列的持久化记录。 */
internal data class ProjectExportQueueRecord(
    val spec: ProjectExportBatchSpec,
    val batch: ProjectExportBatch,
)

/**
 * 队列持久化编解码：冻结每个片段的独立参数快照（样式、时间线、片段区间、输出命名与规格），
 * 进程重启后按同一快照重试且不受后续编辑影响。
 */
internal object ProjectExportQueueCodec {
    private const val VERSION = 1

    fun encode(record: ProjectExportQueueRecord): String {
        val spec = record.spec
        val batch = record.batch
        return JSONObject()
            .put("version", VERSION)
            .put("batchId", batch.batchId)
            .put("projectId", spec.projectId ?: JSONObject.NULL)
            .put("projectName", spec.projectName)
            .put("sourceName", spec.sourceName)
            .put("content", spec.content.name)
            .put("scope", spec.scope.name)
            .put("delivery", batch.delivery.name)
            .put("style", encodeStyle(spec.style))
            .put("timeline", encodeTimeline(spec.timeline))
            .put("videoAssetId", spec.videoAssetId ?: JSONObject.NULL)
            .put("videoFingerprint", spec.videoFingerprint ?: JSONObject.NULL)
            .put("frameRateFps", spec.frameRateFps)
            .put("outputFolder", spec.outputFolder)
            .put("createdAtMs", spec.createdAtMs)
            .put("updatedAtMs", batch.updatedAtMs)
            .put("items", JSONArray().apply {
                spec.items.forEach { item ->
                    val runtime = batch.items.firstOrNull { it.itemId == item.itemId }
                    put(JSONObject().apply {
                        put("itemId", item.itemId)
                        put("clipId", item.clipId ?: JSONObject.NULL)
                        put("index", item.index)
                        put("title", item.title)
                        put("range", encodeRange(item.range))
                        put("durationUs", item.durationUs)
                        put("outputName", item.outputName ?: JSONObject.NULL)
                        put("status", (runtime?.status ?: ProjectExportItemStatus.Pending).wire)
                        put("progress", runtime?.progress ?: 0)
                        runtime?.stage?.let { put("stage", it.name) }
                        runtime?.message?.let { put("message", it) }
                        put("retryable", runtime?.retryable ?: true)
                        runtime?.exportTaskId?.let { put("exportTaskId", it) }
                        runtime?.filename?.let { put("filename", it) }
                        runtime?.outputUri?.let { put("outputUri", it) }
                        put("updatedAtMs", runtime?.updatedAtMs ?: 0L)
                    })
                }
            })
            .put("loadError", batch.loadError ?: JSONObject.NULL)
            .toString()
    }

    fun decode(raw: String): ProjectExportQueueRecord? = try {
        val root = JSONObject(raw)
        require(root.getInt("version") == VERSION) { "未知导出队列版本" }
        val projectId = root.opt("projectId") as? String
        val spec = ProjectExportBatchSpec(
            batchId = root.getString("batchId"),
            projectId = projectId,
            projectName = root.optString("projectName"),
            sourceName = root.optString("sourceName"),
            content = ExportContent.valueOf(root.getString("content")),
            scope = ExportScope.valueOf(root.getString("scope")),
            style = decodeStyle(root.getJSONObject("style")),
            timeline = decodeTimeline(root.optJSONArray("timeline")),
            videoAssetId = root.opt("videoAssetId") as? String,
            videoFingerprint = root.opt("videoFingerprint") as? String,
            frameRateFps = root.getInt("frameRateFps"),
            outputFolder = root.optString("outputFolder").ifBlank { "直播弹幕" },
            items = emptyList(),
            createdAtMs = root.optLong("createdAtMs"),
        )
        val specs = mutableListOf<ProjectExportItemSpec>()
        val items = mutableListOf<ProjectExportItem>()
        val array = root.optJSONArray("items") ?: JSONArray()
        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)
            val range = decodeRange(item.getJSONObject("range"))
            val itemSpec = ProjectExportItemSpec(
                itemId = item.getString("itemId"),
                clipId = item.opt("clipId") as? String,
                index = item.getInt("index"),
                title = item.optString("title"),
                range = range,
                durationUs = item.optLong("durationUs"),
                outputName = item.opt("outputName") as? String,
            )
            specs += itemSpec
            items += ProjectExportItem(
                itemId = itemSpec.itemId,
                clipId = itemSpec.clipId,
                index = itemSpec.index,
                title = itemSpec.title,
                startUs = range.startUs,
                endUs = range.endUs,
                durationUs = itemSpec.durationUs,
                outputName = itemSpec.outputName,
                status = ProjectExportItemStatus.fromWire(item.optString("status")) ?: ProjectExportItemStatus.Pending,
                progress = item.optInt("progress"),
                stage = ExportStage.entries.firstOrNull { it.name == item.optString("stage") },
                message = item.optString("message").takeIf { it.isNotBlank() },
                retryable = item.optBoolean("retryable", true),
                exportTaskId = item.optString("exportTaskId").takeIf { it.isNotBlank() },
                filename = item.optString("filename").takeIf { it.isNotBlank() },
                outputUri = item.optString("outputUri").takeIf { it.isNotBlank() },
                updatedAtMs = item.optLong("updatedAtMs"),
            )
        }
        val batch = ProjectExportBatch(
            batchId = spec.batchId,
            projectId = projectId,
            content = spec.content,
            delivery = Delivery.valueOf(root.optString("delivery", Delivery.Separate.name)),
            items = items,
            loadError = (root.opt("loadError") as? String)?.takeIf { it.isNotBlank() },
            updatedAtMs = root.optLong("updatedAtMs"),
        )
        ProjectExportQueueRecord(spec.copy(items = specs), batch)
    } catch (_: Exception) {
        null
    }

    private fun encodeRange(range: ExportRange) = JSONObject().apply {
        put("startUs", range.startUs)
        range.endUs?.let { put("endUs", it) }
        put("keepContext", range.keepContext)
    }

    private fun decodeRange(raw: JSONObject) = ExportRange(
        startUs = raw.optLong("startUs"),
        endUs = if (raw.has("endUs") && !raw.isNull("endUs")) raw.optLong("endUs") else null,
        keepContext = raw.optBoolean("keepContext", true),
    )

    private fun encodeTimeline(comments: List<Comment>) = JSONArray().apply {
        comments.forEach { comment ->
            put(JSONArray().put(comment.timeMs).put(comment.nickname).put(comment.message))
        }
    }

    private fun decodeTimeline(array: JSONArray?): List<Comment> {
        if (array == null) return emptyList()
        return List(array.length()) { index ->
            val item = array.getJSONArray(index)
            Comment(item.getLong(0), item.optString(1), item.optString(2))
        }
    }

    private fun encodeTextFormat(format: TextFormat) = JSONObject()
        .put("bold", format.bold).put("italic", format.italic).put("underline", format.underline)

    private fun decodeTextFormat(raw: JSONObject?) = raw?.let {
        TextFormat(it.optBoolean("bold"), it.optBoolean("italic"), it.optBoolean("underline"))
    }

    private fun encodeRect(rect: NormalizedRect) = JSONObject()
        .put("left", rect.left.toDouble()).put("top", rect.top.toDouble())
        .put("right", rect.right.toDouble()).put("bottom", rect.bottom.toDouble())

    private fun decodeRect(raw: JSONObject?, allowOverflow: Boolean = false) = raw?.let {
        NormalizedRect.fromEdges(
            it.optDouble("left").toFloat(), it.optDouble("top").toFloat(),
            it.optDouble("right").toFloat(), it.optDouble("bottom").toFloat(),
            allowOverflow = allowOverflow,
        )
    }

    private fun encodeStyle(style: VideoStyle) = JSONObject().apply {
        put("size", style.size.storageKey)
        put("background", style.background)
        put("fontSize", style.text.fontSizePx)
        put("fontFamily", style.text.family.name)
        put("nicknameColor", style.text.nicknameColor)
        put("messageColor", style.text.messageColor)
        put("nicknameFormat", encodeTextFormat(style.text.nicknameFormat))
        put("messageFormat", encodeTextFormat(style.text.messageFormat))
        put("row", style.row).put("visible", style.visible)
        put("animationMs", style.animationMs).put("offsetMs", style.offsetMs).put("durationMs", style.durationMs)
        put("solidRegion", encodeRect(style.solidRegion))
        put("videoRegion", encodeRect(style.videoRegion))
        put("videoFitMode", style.videoFitMode.name)
        put("videoKeepAudio", style.videoKeepAudio)
        put("scaleLongEdge", style.textScaleByLongEdge)
        style.speech?.let { track ->
            put("speech", JSONArray().apply {
                for (cue in track.cues) put(JSONArray().put(cue.startMs).put(cue.endMs).put(cue.text))
            })
        }
        style.customBackground?.let { background ->
            put("customBackground", JSONObject().apply {
                put("imageId", background.image.id)
                put("width", background.image.width).put("height", background.image.height)
                put("region", encodeRect(background.region))
                background.name?.let { put("name", it) }
            })
        }
    }

    private fun decodeStyle(raw: JSONObject): VideoStyle {
        val size = VideoFrameSize.restore(raw.optString("size"), null) ?: VideoStyle().size
        val nicknameFormat = decodeTextFormat(raw.optJSONObject("nicknameFormat")) ?: TextFormat.NicknameDefault
        val messageFormat = decodeTextFormat(raw.optJSONObject("messageFormat")) ?: TextFormat()
        val custom = raw.optJSONObject("customBackground")?.let { background ->
            CustomBackground(
                image = BackgroundImage(
                    background.getString("imageId"),
                    background.optInt("width", 1).coerceAtLeast(1),
                    background.optInt("height", 1).coerceAtLeast(1),
                ),
                region = decodeRect(background.optJSONObject("region")) ?: NormalizedRect.Default,
                name = background.optString("name").takeIf { it.isNotBlank() },
            )
        }
        return VideoStyle(
            size = size,
            speech = if (raw.has("speech")) raw.getJSONArray("speech").let { list ->
                SpeechTrack(List(list.length()) { index ->
                    val cue = list.getJSONArray(index)
                    SpeechCue(cue.getLong(0), cue.getLong(1), cue.getString(2))
                })
            } else null,
            background = raw.optInt("background", VideoStyle.GREEN),
            text = DanmuTextStyle(
                fontSizePx = raw.optInt("fontSize", 26),
                family = CommentFont.entries.firstOrNull { it.name == raw.optString("fontFamily") } ?: CommentFont.SansSerif,
                nicknameColor = raw.optInt("nicknameColor", VideoStyle.DEFAULT_NICKNAME),
                messageColor = raw.optInt("messageColor", VideoStyle.DEFAULT_BODY_COLOR),
                nicknameFormat = nicknameFormat,
                messageFormat = messageFormat,
            ),
            row = raw.optInt("row", 68),
            visible = raw.optInt("visible", 6),
            animationMs = raw.optInt("animationMs", 250),
            offsetMs = raw.optInt("offsetMs", 0),
            durationMs = raw.optInt("durationMs", 0),
            customBackground = custom,
            solidRegion = decodeRect(raw.optJSONObject("solidRegion")) ?: NormalizedRect.Full,
            videoRegion = decodeRect(raw.optJSONObject("videoRegion"), allowOverflow = true) ?: NormalizedRect.Full,
            videoFitMode = VideoFitMode.entries.firstOrNull { it.name == raw.optString("videoFitMode") } ?: VideoFitMode.Fit,
            videoKeepAudio = raw.optBoolean("videoKeepAudio", true),
            textScaleByLongEdge = raw.opt("scaleLongEdge") as? Boolean,
        )
    }
}
