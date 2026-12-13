package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.data.export.avcSurfaceEncoders
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Singleton
internal class CustomTemplateStore @Inject constructor(
    @ApplicationContext context: Context,
    private val files: BackgroundImageFiles,
) : CustomTemplates {
    private val store = PreferenceDataStoreFactory.create {
        File(context.noBackupFilesDir, "custom_templates.preferences_pb")
    }
    private val mutex = Mutex()
    private var swept = false

    override suspend fun importImage(uri: String) = files.import(uri)

    override suspend fun discardDraft(image: BackgroundImage) {
        if (image.id.startsWith("draft-")) withContext(Dispatchers.IO) { files.delete(image.id) }
    }

    override suspend fun list() = access {
        sortedWith(compareByDescending<CustomVideoTemplate> { it.lastUsedAt != null }
            .thenByDescending { it.lastUsedAt ?: it.updatedAt })
            .map { it.copy(missingImage = !files.exists(it.background.image)) }
    }

    override suspend fun open(id: String, use: Boolean): VideoStyle = access {
        val entry = find(id)
        val original = entry.background
        if (!files.exists(original.image) && !use) return@access entry.style
        val copy = files.copy(original.image, "draft-${UUID.randomUUID()}")
        if (use) {
            try {
                recordUsage(id)
            } catch (error: Throwable) {
                files.delete(copy.id)
                throw error
            }
        }
        entry.style.copy(customBackground = original.copy(image = copy))
    }

    override suspend fun save(id: String?, name: String, style: VideoStyle): CustomVideoTemplate = access {
        saveEntry(id?.let { find(it) }, name, style)
    }

    override suspend fun markUsed(id: String) = access {
        recordUsage(id)
    }

    override suspend fun rename(id: String, name: String) = access {
        val entry = find(id)
        val title = checkedName(name)
        write(map {
            if (it.id == id) entry.copy(name = title, updatedAt = System.currentTimeMillis(),
                style = entry.style.copy(customBackground = entry.background.copy(name = title))) else it
        })
    }

    override suspend fun duplicate(id: String, name: String) {
        access { saveEntry(null, name, find(id).style) }
    }

    override suspend fun delete(id: String) = access {
        val entry = find(id)
        withContext(NonCancellable) {
            write(filterNot { it.id == id })
            files.delete(entry.background.image.id)
        }
    }

    override suspend fun supportsOutput(size: VideoFrameSize): Boolean = withContext(Dispatchers.IO) {
        avcSurfaceEncoders().any { it.supports(size.width, size.height, VideoStyle.FPS) }
    }

    override suspend fun supportedOutputs(sizes: List<VideoFrameSize>): Set<VideoFrameSize> = withContext(Dispatchers.IO) {
        val encoders = avcSurfaceEncoders()
        sizes.filterTo(mutableSetOf()) { size ->
            encoders.any { it.supports(size.width, size.height, VideoStyle.FPS) }
        }
    }

    override suspend fun outputSizes(image: BackgroundImage): List<VideoFrameSize> = withContext(Dispatchers.IO) {
        val encoders = avcSurfaceEncoders()
        val ratio = image.width.toDouble() / image.height
        val standard = when {
            abs(ratio - 16.0 / 9) < .001 -> listOf(VideoSize.LANDSCAPE_MEDIUM, VideoSize.LANDSCAPE_LARGE, VideoSize.LANDSCAPE_SMALL)
            abs(ratio - 9.0 / 16) < .001 -> listOf(VideoSize.PORTRAIT_MEDIUM, VideoSize.PORTRAIT_LARGE, VideoSize.PORTRAIT_SMALL)
            else -> emptyList()
        }
        if (standard.isNotEmpty()) {
            return@withContext standard.filter { size -> encoders.any { it.supports(size.width, size.height, VideoStyle.FPS) } }
        }
        listOf(1280, 1920, 960).mapNotNull { longSide ->
            encoders.mapNotNull { encoder ->
                val alignW = maxOf(2, encoder.video.widthAlignment)
                val alignH = maxOf(2, encoder.video.heightAlignment)
                val width = aligned(if (ratio >= 1) longSide.toDouble() else longSide * ratio, alignW)
                val height = aligned(if (ratio >= 1) longSide / ratio else longSide.toDouble(), alignH)
                if (VideoFrameSize.isValid(width, height) && encoder.supports(width, height, VideoStyle.FPS)) {
                    VideoFrameSize.Custom(width, height)
                } else null
            }.minByOrNull { abs(it.ratio - ratio) }
        }.distinct()
    }

    private fun aligned(side: Double, alignment: Int) =
        ((side / alignment).roundToInt() * alignment).coerceAtLeast(
            (VideoFrameSize.MIN_SIDE + alignment - 1) / alignment * alignment,
        )

    private suspend fun <T> access(action: suspend List<CustomVideoTemplate>.() -> T): T =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val entries = read()
                if (!swept) {
                    files.sweep("template-", entries.mapTo(mutableSetOf()) { it.background.image.id })
                    swept = true
                }
                entries.action()
            }
        }

    private suspend fun List<CustomVideoTemplate>.recordUsage(id: String) {
        val now = System.currentTimeMillis()
        if (any { it.id == id }) write(map { if (it.id == id) it.copy(lastUsedAt = now) else it })
    }

    private fun List<CustomVideoTemplate>.find(id: String): CustomVideoTemplate =
        firstOrNull { it.id == id } ?: throw IOException("模板已被删除")

    private suspend fun List<CustomVideoTemplate>.saveEntry(
        existing: CustomVideoTemplate?,
        name: String,
        style: VideoStyle,
    ): CustomVideoTemplate {
        val title = checkedName(name)
        val background = requireNotNull(style.customBackground) { "请先选择背景图片" }
        val oldImage = existing?.background?.image
        val image = if (oldImage == background.image) background.image
            else files.copy(background.image, "template-${UUID.randomUUID()}")
        val now = System.currentTimeMillis()
        val entry = CustomVideoTemplate(existing?.id ?: UUID.randomUUID().toString(), title,
            style.copy(customBackground = background.copy(image = image, name = title)),
            existing?.createdAt ?: now, now, existing?.lastUsedAt)
        withContext(NonCancellable) {
            try {
                write(filterNot { it.id == entry.id } + entry)
            } catch (error: Throwable) {
                if (image != oldImage) files.delete(image.id)
                throw error
            }
            if (oldImage != null && oldImage != image) files.delete(oldImage.id)
        }
        return entry
    }

    private fun checkedName(name: String) = name.trim().also {
        require(it.length in 1..80) { "请输入 1–80 个字符的模板名称" }
    }

    private suspend fun read(): List<CustomVideoTemplate> {
        val raw = store.data.first()[KEY] ?: return emptyList()
        val root = JSONObject(raw)
        check(root.getInt("version") == 1) { "无法读取此版本的模板" }
        val records = root.getJSONArray("templates")
        return List(records.length()) { index -> decode(records.getJSONObject(index)) }
    }

    private suspend fun write(entries: List<CustomVideoTemplate>) {
        val records = JSONArray()
        entries.forEach { records.put(encode(it)) }
        store.edit { it[KEY] = JSONObject().put("version", 1).put("templates", records).toString() }
    }

    private fun encode(entry: CustomVideoTemplate): JSONObject {
        val style = entry.style
        val picture = entry.background
        return JSONObject()
            .put("id", entry.id).put("name", entry.name)
            .put("created", entry.createdAt).put("updated", entry.updatedAt).put("used", entry.lastUsedAt)
            .put("image", picture.image.id).put("imageWidth", picture.image.width).put("imageHeight", picture.image.height)
            .put("left", picture.region.left.toDouble()).put("top", picture.region.top.toDouble())
            .put("right", picture.region.right.toDouble()).put("bottom", picture.region.bottom.toDouble())
            .put("size", style.size.storageKey).put("background", style.background).put("nickname", style.nickname)
            .put("body", style.bodyColor).put("nicknameFormat", style.text.nicknameFormat.toFlags())
            .put("messageFormat", style.text.messageFormat.toFlags()).put("face", style.typeface.name).put("font", style.font)
            .put("row", style.row).put("visible", style.visible).put("animation", style.animationMs)
            .put("offset", style.offsetMs).put("duration", style.durationMs)
            .put("videoRegion", JSONObject()
                .put("left", style.videoRegion.left.toDouble()).put("top", style.videoRegion.top.toDouble())
                .put("right", style.videoRegion.right.toDouble()).put("bottom", style.videoRegion.bottom.toDouble()))
            .put("videoFit", style.videoFitMode.name).put("videoAudio", style.videoKeepAudio)
    }

    private fun decode(record: JSONObject): CustomVideoTemplate {
        val name = record.getString("name")
        val region = NormalizedRect(record.getDouble("left").toFloat(), record.getDouble("top").toFloat(),
            record.getDouble("right").toFloat(), record.getDouble("bottom").toFloat())
        val image = BackgroundImage(record.getString("image"), record.getInt("imageWidth"), record.getInt("imageHeight"))
        val font = CommentFont.entries.firstOrNull { it.name == record.optString("face") } ?: CommentFont.SansSerif
        val style = VideoStyle(
            size = requireNotNull(VideoFrameSize.restore(record.getString("size"), null)),
            background = record.optInt("background", VideoStyle.GREEN),
            row = record.getInt("row"),
            visible = record.getInt("visible"), animationMs = record.getInt("animation"),
            offsetMs = record.getInt("offset"), durationMs = record.getInt("duration"),
            text = DanmuTextStyle(
                fontSizePx = record.getInt("font"), nicknameColor = record.getInt("nickname"),
                messageColor = record.optInt("body", VideoStyle.DEFAULT_BODY_COLOR), family = font,
                nicknameFormat = record.optInt("nicknameFormat", -1).toTextFormat(TextFormat.NicknameDefault),
                messageFormat = record.optInt("messageFormat", -1).toTextFormat(TextFormat()),
            ),
            customBackground = CustomBackground(image, region, name),
            videoRegion = record.optJSONObject("videoRegion")?.let {
                NormalizedRect.fromEdges(it.optDouble("left").toFloat(), it.optDouble("top").toFloat(),
                    it.optDouble("right").toFloat(), it.optDouble("bottom").toFloat(), allowOverflow = true)
            } ?: NormalizedRect.Full,
            videoFitMode = VideoFitMode.entries.firstOrNull { it.name == record.optString("videoFit") }
                ?: VideoFitMode.Fit,
            videoKeepAudio = record.optBoolean("videoAudio", true),
        )
        return CustomVideoTemplate(record.getString("id"), name, style, record.getLong("created"),
            record.getLong("updated"), record.optLong("used").takeIf { it > 0 })
    }

    private companion object {
        val KEY = stringPreferencesKey("catalog")
    }
}
