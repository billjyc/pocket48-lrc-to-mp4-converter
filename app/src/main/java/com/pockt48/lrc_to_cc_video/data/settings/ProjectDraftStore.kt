package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.FrameRateFieldState
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 读取草稿的视频素材引用；旧草稿没有该字段时返回 null，兼容纯弹幕模式。 */
internal fun JSONObject.videoSourceId(): String? = optString("video").takeUnless(String::isBlank)

/**
 * 严格读取草稿中的项目级帧率字段（仅类型/范围解析，不含业务校验）。
 * 缺失、JSON null 返回 null 且不触发诊断；非整数类型或超出 Int 范围返回 null 并回调 [onInvalid]。
 */
internal fun parseFrameRateFps(record: JSONObject, onInvalid: (String) -> Unit = {}): Int? {
    if (!record.has("frameRateFps") || record.isNull("frameRateFps")) return null
    return when (val raw = record.opt("frameRateFps")) {
        is Int -> raw
        is Long -> if (raw in Int.MIN_VALUE..Int.MAX_VALUE) {
            raw.toInt()
        } else {
            onInvalid("frameRateFps out of Int range: $raw")
            null
        }
        else -> {
            onInvalid("frameRateFps invalid type: ${raw?.let { it::class.java.simpleName } ?: "null"}")
            null
        }
    }
}

/** 项目级帧率写入草稿记录：null 清除字段，保持未初始化语义。 */
internal fun JSONObject.storeFrameRateFps(frameRateFps: Int?) {
    if (frameRateFps == null) remove("frameRateFps") else put("frameRateFps", frameRateFps)
}

@Singleton
internal class ProjectDraftStore @Inject constructor(
    @param:ApplicationContext context: Context,
    private val images: BackgroundImageFiles,
    @param:Named("cpu") private val cpu: CoroutineDispatcher,
) : ProjectDrafts {
    private val directory = File(context.noBackupFilesDir, "active-project")
    private val manifest = AtomicFile(File(directory, "project.json"))
    private val mutex = Mutex()

    override suspend fun restore(): ProjectDraft? = withContext(Dispatchers.IO) {
        mutex.withLock {
            decodeDraft(read())
        }
    }

    override suspend fun open(id: String): ProjectDraft? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = read(id) ?: return@withLock null
            val draft = decodeDraft(record) ?: return@withLock null
            activate(record)
            draft
        }
    }

    private suspend fun decodeDraft(record: JSONObject?): ProjectDraft? {
        val id = record?.getString("id")
        val style = record?.getJSONObject("style")?.let(::decode)
        if (record == null || id == null || style == null) return null
        check(style.customBackground?.image?.let(images::exists) != false) { "草稿背景已丢失" }
        val context = currentCoroutineContext()
        val source = sourceFor(record).inputStream().use { Lrc.readText(it) { context.ensureActive() } }
        val document = withContext(cpu) { Lrc.parse(source) { ensureActive() } }
        val originalSource = record.optString("source").takeUnless(String::isBlank)?.let { value ->
            when (record.optString("sourceType")) {
                "file" -> CommentSource.File(value)
                "link" -> CommentSource.Link(value)
                "video" -> CommentSource.VideoProject(value)
                else -> null
            }
        }
        var frameRateInvalidType = false
        val frameRateFps = parseFrameRateFps(record) { reason ->
            frameRateInvalidType = true
            Log.w("ProjectDraftStore", "Ignoring draft $reason")
        }
        val frameRateFieldState = when {
            frameRateInvalidType -> FrameRateFieldState.InvalidType
            frameRateFps == null -> FrameRateFieldState.Uninitialized
            else -> FrameRateFieldState.Parsed
        }
        return ProjectDraft(id, ImportedComments(record.getString("name"), document, source), style,
            originalSource ?: if (document.comments.isEmpty() && record.videoSourceId() != null) CommentSource.VideoProject(id) else null,
            record.optJSONObject("baseline")?.let(::decode) ?: VideoStyle(),
            record.optLong("positionUs", -1).takeIf { it >= 0 }
                ?: record.optLong("position", -1).takeIf { it >= 0 }?.times(1_000),
            record.optJSONObject("exportRange")?.let {
                ExportRange(it.optLong("startUs"), it.optLong("endUs", -1).takeIf { end -> end >= 0 },
                    it.optBoolean("keepContext", true))
            } ?: ExportRange(),
            record.videoSourceId(),
            record.optJSONObject("replay")?.let(::decodeReplay),
            ExportMode.entries.firstOrNull { it.name == record.optString("exportMode") },
            frameRateFps,
            frameRateFieldState)
    }

    override suspend fun replace(draft: ProjectDraft): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val previous = read(draft.id)
            val text = checkNotNull(draft.imported.sourceText) { "无法保存导入素材" }
            check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
            val target = source(UUID.randomUUID().toString())
            try {
                FileOutputStream(target).use { output ->
                    output.write(text.toByteArray(Charsets.UTF_8))
                    output.fd.sync()
                }
                val record = JSONObject().put("version", 1).put("id", draft.id).put("name", draft.imported.name)
                    .put("baseline", encode(draft.baseline.copy(customBackground = null), null))
                    .put("exportRange", encodeRange(draft.exportRange))
                    .put("sourceFile", target.name)
                draft.videoSourceId?.let { record.put("video", it) }
                draft.replay?.let { record.put("replay", encodeReplay(it)) }
                draft.exportMode?.let { record.put("exportMode", it.name) }
                record.storeFrameRateFps(draft.frameRateFps)
                when (val original = draft.source) {
                    is CommentSource.File -> record.put("sourceType", "file").put("source", original.uri)
                    is CommentSource.Link -> record.put("sourceType", "link").put("source", original.address)
                    is CommentSource.VideoProject -> record.put("sourceType", "video").put("source", original.projectId)
                    null -> Unit
                }
                persist(record, previous, draft.style, activate = true)
            } catch (error: Throwable) {
                remove(target)
                throw error
            }
            previous?.let { remove(sourceFor(it)) }
        }
    }

    override suspend fun rename(id: String, name: String): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = checkNotNull(read(id)) { "当前草稿已变更" }
            if (record.getString("name") != name) write(record.put("name", name))
        }
    }

    override suspend fun delete(id: String): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = read(id) ?: return@withLock
            val localSource = sourceFor(record)
            val imageId = record.optJSONObject("style")?.optJSONObject("picture")?.optString("image")
            archive(id).delete()
            if (read()?.getString("id") == id) manifest.delete()
            check(read(id) == null) { "无法删除当前草稿" }
            remove(localSource)
            imageId?.takeIf { it.startsWith("project-") }?.let(images::delete)
        }
    }

    override suspend fun updateStyle(id: String, style: VideoStyle, range: ExportRange?): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val previous = read(id) ?: return@withLock
            if (range != null) previous.put("exportRange", encodeRange(range))
            persist(previous, previous, style)
        }
    }

    override suspend fun updateVideo(id: String, videoSourceId: String?): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = read(id) ?: return@withLock
            if (record.videoSourceId() == videoSourceId) return@withLock
            if (videoSourceId == null) record.remove("video") else record.put("video", videoSourceId)
            write(record)
        }
    }

    override suspend fun updateExportMode(id: String, mode: ExportMode): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = read(id) ?: return@withLock
            if (record.optString("exportMode") != mode.name) write(record.put("exportMode", mode.name))
        }
    }

    override suspend fun updatePosition(id: String, positionUs: Long): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = read(id) ?: return@withLock
            if (record.optLong("positionUs", -1) != positionUs) {
                write(record.put("positionUs", positionUs).put("position", positionUs / 1_000))
            }
        }
    }

    override suspend fun updateFrameRate(id: String, frameRateFps: Int?): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val record = read(id) ?: return@withLock
            val current = parseFrameRateFps(record)
            if (current == frameRateFps) return@withLock
            record.storeFrameRateFps(frameRateFps)
            write(record)
        }
    }

    private fun encodeRange(range: ExportRange) = JSONObject()
        .put("startUs", range.startUs)
        .put("endUs", range.endUs)
        .put("keepContext", range.keepContext)

    private fun encodeReplay(replay: ReplayMediaSource) = JSONObject()
        .put("liveId", replay.liveId)
        .put("playlistUrl", replay.playlistUrl)
        .put("title", replay.title)
        .put("streamerName", replay.streamerName)
        .put("startedAtMs", replay.startedAtMs)
        .put("coverUrl", replay.coverUrl)

    private fun decodeReplay(raw: JSONObject) = ReplayMediaSource(
        liveId = raw.getString("liveId"),
        playlistUrl = raw.getString("playlistUrl"),
        title = raw.optString("title"),
        streamerName = raw.optString("streamerName"),
        startedAtMs = raw.optLong("startedAtMs"),
        coverUrl = raw.opt("coverUrl") as? String,
    )

    private suspend fun persist(record: JSONObject, previous: JSONObject?, style: VideoStyle, activate: Boolean = false) {
        val old = previous?.optJSONObject("style")?.optJSONObject("picture")
        val oldImageId = old?.getString("image")
        val picture = style.customBackground
        val image = picture?.image
        val retained = when {
            image == null -> null
            image.id == oldImageId -> image
            oldImageId != null && old.optString("source") == image.id -> image.copy(id = oldImageId)
            else -> images.copy(image, "project-${UUID.randomUUID()}")
        }
        try {
            val stored = style.copy(customBackground = retained?.let { checkNotNull(picture).copy(image = it) })
            record.put("style", encode(stored, image?.id))
            if (activate) activate(record) else write(record)
        } catch (error: Throwable) {
            retained?.id?.takeUnless { it == oldImageId }?.let(images::delete)
            throw error
        }
        oldImageId?.takeUnless { it == retained?.id }?.let(images::delete)
    }

    private fun archive(id: String): AtomicFile {
        UUID.fromString(id)
        return AtomicFile(File(directory, "$id.json"))
    }

    private fun activate(record: JSONObject) {
        val previous = read()
        val id = record.getString("id")
        if (previous != null && previous.getString("id") != id) {
            write(previous, archive(previous.getString("id")))
        }
        write(record, manifest)
        archive(id).delete()
    }

    private fun read(id: String): JSONObject? =
        read()?.takeIf { it.getString("id") == id } ?: read(archive(id))

    private fun write(record: JSONObject, target: AtomicFile =
        if (read()?.getString("id") == record.getString("id")) manifest else archive(record.getString("id"))) {
        val stream = target.startWrite()
        try {
            stream.write(record.toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(stream)
        } catch (error: Throwable) {
            target.failWrite(stream)
            throw error
        }
    }

    private fun read(target: AtomicFile = manifest): JSONObject? = try {
        target.openRead().bufferedReader().use { JSONObject(it.readText()) }.also {
            check(it.getInt("version") == 1) { "不支持此版本的草稿" }
        }
    } catch (error: FileNotFoundException) {
        if (target.baseFile.exists()) throw error else null
    }

    private fun sourceFor(record: JSONObject): File =
        source(record.optString("sourceFile").removeSuffix(".lrc").ifBlank { record.getString("id") })

    private fun source(id: String): File {
        UUID.fromString(id)
        return File(directory, "$id.lrc")
    }

    private fun remove(file: File) {
        if (!file.delete() && file.exists()) Log.w("ProjectDraftStore", "Could not discard an unused draft source")
    }

    private fun encode(style: VideoStyle, imageSource: String?): JSONObject {
        val raw = JSONObject().put("size", style.size.storageKey).put("background", style.background)
            .put("nickname", style.nickname).put("body", style.bodyColor).put("nicknameFormat", style.text.nicknameFormat.toFlags())
            .put("messageFormat", style.text.messageFormat.toFlags()).put("face", style.typeface.name)
            .put("font", style.font).put("row", style.row).put("visible", style.visible)
            .put("animation", style.animationMs).put("offset", style.offsetMs).put("duration", style.durationMs)
            .put("solidRegion", JSONObject()
                .put("left", style.solidRegion.left.toDouble()).put("top", style.solidRegion.top.toDouble())
                .put("right", style.solidRegion.right.toDouble()).put("bottom", style.solidRegion.bottom.toDouble()))
            .put("videoRegion", JSONObject()
                .put("left", style.videoRegion.left.toDouble()).put("top", style.videoRegion.top.toDouble())
                .put("right", style.videoRegion.right.toDouble()).put("bottom", style.videoRegion.bottom.toDouble()))
            .put("videoFit", style.videoFitMode.name).put("videoAudio", style.videoKeepAudio)
        style.customBackground?.let { picture ->
            raw.put("picture", JSONObject().put("image", picture.image.id).put("source", imageSource)
                .put("width", picture.image.width).put("height", picture.image.height).put("name", picture.name)
                .put("left", picture.region.left.toDouble()).put("top", picture.region.top.toDouble())
                .put("right", picture.region.right.toDouble()).put("bottom", picture.region.bottom.toDouble()))
        }
        return raw
    }

    private fun decode(raw: JSONObject): VideoStyle = VideoStyle(
        size = checkNotNull(VideoFrameSize.restore(raw.getString("size"), null)),
        background = raw.getInt("background"), row = raw.getInt("row"), visible = raw.getInt("visible"),
        text = DanmuTextStyle(
            fontSizePx = raw.getInt("font"), nicknameColor = raw.getInt("nickname"), messageColor = raw.getInt("body"),
            family = CommentFont.entries.firstOrNull { it.name == raw.optString("face") } ?: CommentFont.SansSerif,
            nicknameFormat = raw.optInt("nicknameFormat", -1).toTextFormat(TextFormat.NicknameDefault),
            messageFormat = raw.optInt("messageFormat", -1).toTextFormat(TextFormat()),
        ),
        animationMs = raw.getInt("animation"), offsetMs = raw.getInt("offset"), durationMs = raw.getInt("duration"),
        solidRegion = raw.optJSONObject("solidRegion")?.let {
            NormalizedRect.fromEdges(it.optDouble("left").toFloat(), it.optDouble("top").toFloat(),
                it.optDouble("right").toFloat(), it.optDouble("bottom").toFloat())
        } ?: NormalizedRect.Full,
        videoRegion = raw.optJSONObject("videoRegion")?.let {
            NormalizedRect.fromEdges(it.optDouble("left").toFloat(), it.optDouble("top").toFloat(),
                it.optDouble("right").toFloat(), it.optDouble("bottom").toFloat(), allowOverflow = true)
        } ?: NormalizedRect.Full,
        videoFitMode = VideoFitMode.entries.firstOrNull { it.name == raw.optString("videoFit") } ?: VideoFitMode.Fit,
        videoKeepAudio = raw.optBoolean("videoAudio", true),
        customBackground = raw.optJSONObject("picture")?.let {
            CustomBackground(BackgroundImage(it.getString("image"), it.getInt("width"), it.getInt("height")),
                NormalizedRect(it.getDouble("left").toFloat(), it.getDouble("top").toFloat(),
                    it.getDouble("right").toFloat(), it.getDouble("bottom").toFloat()),
                it.optString("name").ifBlank { null })
        },
    )
}
