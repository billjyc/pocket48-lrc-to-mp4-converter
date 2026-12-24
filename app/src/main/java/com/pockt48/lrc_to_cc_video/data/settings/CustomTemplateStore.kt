package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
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
import com.pockt48.lrc_to_cc_video.domain.model.visualAspect
import com.pockt48.lrc_to_cc_video.domain.model.visualSize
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
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** 库图片、临时编辑副本与项目图拥有不同生命周期。 */
internal interface TemplateImages {
    suspend fun import(uri: String): BackgroundImage
    suspend fun copy(image: BackgroundImage, id: String): BackgroundImage
    fun exists(image: BackgroundImage): Boolean
    fun validate(image: BackgroundImage)
    fun delete(id: String)
    fun sweep(keep: Set<String>)
}

@Singleton
internal class CustomTemplateStore(
    private val store: DataStore<Preferences>,
    private val files: TemplateImages,
) : CustomTemplates {
    @Inject
    constructor(@ApplicationContext context: Context, images: BackgroundImageFiles) : this(
        PreferenceDataStoreFactory.create { File(context.noBackupFilesDir, "custom_templates.preferences_pb") },
        object : TemplateImages {
            override suspend fun import(uri: String) = images.import(uri)
            override suspend fun copy(image: BackgroundImage, id: String) = images.copy(image, id)
            override fun exists(image: BackgroundImage) = images.exists(image)
            override fun validate(image: BackgroundImage) {
                images.decode(image, 256).recycle()
            }
            override fun delete(id: String) = images.delete(id)
            override fun sweep(keep: Set<String>) = images.sweep("template-", keep)
        },
    )

    private val mutex = Mutex()
    private var swept = false
    private val writes = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val changes = writes.asSharedFlow()

    override suspend fun importImage(uri: String) = files.import(uri)

    override suspend fun discardDraft(image: BackgroundImage) {
        if (image.id.startsWith("draft-")) withContext(Dispatchers.IO) { files.delete(image.id) }
    }

    override suspend fun list() = access {
        entries.sortedWith(compareByDescending<CustomVideoTemplate> { it.lastUsedAt != null }
            .thenByDescending { it.lastUsedAt ?: it.updatedAt })
            .map { entry ->
                val image = entry.background?.image
                entry.copy(missingImage = image != null && !files.exists(image))
            }
    }

    override suspend fun open(id: String, use: Boolean): VideoStyle {
        var draft: BackgroundImage? = null
        try {
            return access {
                val style = find(id).style
                val background = style.customBackground ?: return@access style
                if (!files.exists(background.image)) {
                    if (use) throw IOException("背景图片已丢失，请在我的模板中更换图片")
                    return@access style
                }
                if (use) files.validate(background.image)
                val copy = files.copy(background.image, "draft-${UUID.randomUUID()}")
                draft = copy
                style.copy(customBackground = background.copy(image = copy))
            }
        } catch (error: Throwable) {
            // 从 IO 调度器返回时也可能收到取消，调用方尚未接管副本。
            draft?.let { withContext(NonCancellable) { discardDraft(it) } }
            throw error
        }
    }

    override suspend fun save(id: String?, name: String, style: VideoStyle): CustomVideoTemplate = access {
        saveEntry(id?.let { find(it) }, name, style)
    }

    override suspend fun markUsed(id: String) = access {
        if (entries.any { it.id == id }) {
            record(id).put("used", System.currentTimeMillis())
            write()
        }
    }

    override suspend fun rename(id: String, name: String) = access {
        record(id).put("name", checkedName(name)).put("updated", System.currentTimeMillis())
        write()
    }

    override suspend fun duplicate(id: String, name: String) {
        access { saveEntry(null, name, find(id).style) }
    }

    override suspend fun delete(id: String) = access {
        val entry = find(id)
        records.remove(entries.indexOf(entry))
        withContext(NonCancellable) {
            write()
            releasePrevious(entry)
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

    private suspend fun <T> access(action: suspend Catalog.() -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            val raw = store.data.first()[KEY]
            val root = raw?.let { JSONObject(it) } ?: JSONObject().put("version", 1).put("templates", JSONArray())
            check(root.getInt("version") in 1..2) { "无法读取此版本的模板" }
            val catalog = Catalog(root)
            // 只有所有条目完整解码并且 ID 唯一时，才能确认哪些图片无人引用。
            if (!swept) {
                files.sweep(catalog.entries.mapNotNullTo(mutableSetOf()) { it.background?.image?.id })
                swept = true
            }
            catalog.action()
        }
    }

    /** 保留原始目录和每个条目的 JSON，只替换显式保存的条目。 */
    private inner class Catalog(private val root: JSONObject) {
        val records = root.getJSONArray("templates")
        val entries = List(records.length()) { decodeTemplate(records.getJSONObject(it)) }

        init {
            check(entries.distinctBy { it.id }.size == entries.size) { "模板编号重复，无法安全更新模板库" }
        }

        fun find(id: String): CustomVideoTemplate =
            entries.firstOrNull { it.id == id } ?: throw IOException("模板已被删除")

        fun record(id: String): JSONObject = records.getJSONObject(entries.indexOf(find(id)))

        suspend fun write() {
            store.edit { it[KEY] = root.toString() }
            writes.emit(Unit)
        }

        fun releasePrevious(entry: CustomVideoTemplate) {
            val imageId = entry.background?.image?.id ?: return
            if (imageId.startsWith("template-") && entries.none { it.id != entry.id && it.background?.image?.id == imageId }) {
                files.delete(imageId)
            }
        }

        suspend fun saveEntry(existing: CustomVideoTemplate?, name: String, style: VideoStyle): CustomVideoTemplate {
            val title = checkedName(name)
            val source = style.customBackground?.image
            val previous = existing?.background?.image
            val image = source?.let {
                if (!files.exists(it)) throw IOException("背景图片已丢失，请更换图片")
                files.validate(it)
                if (it == previous) it else files.copy(it, "template-${UUID.randomUUID()}")
            }
            return withContext(NonCancellable) {
                val result = try {
                    val now = System.currentTimeMillis()
                    val entry = CustomVideoTemplate(
                        existing?.id ?: UUID.randomUUID().toString(), title,
                        style.copy(customBackground = image?.let { CustomBackground(it, style.commentRegion, title) }),
                        existing?.createdAt ?: now, now, existing?.lastUsedAt,
                    )
                    val raw = encodeVisualTemplate(entry)
                    val decoded = decodeTemplate(raw)
                    if (existing == null) records.put(raw) else records.put(entries.indexOf(existing), raw)
                    write()
                    decoded
                } catch (error: Throwable) {
                    if (image != null && image != previous) files.delete(image.id)
                    throw error
                }
                if (existing != null && previous != image) releasePrevious(existing)
                result
            }
        }
    }

    private fun checkedName(name: String) = name.trim().also {
        require(it.length in 1..80) { "请输入 1–80 个字符的模板名称" }
    }

    private companion object {
        val KEY = stringPreferencesKey("catalog")
    }
}

private fun encodeVisualTemplate(entry: CustomVideoTemplate): JSONObject {
    val style = entry.style
    val region = style.commentRegion
    return JSONObject()
        .put("version", 2).put("id", entry.id).put("name", entry.name)
        .put("created", entry.createdAt).put("updated", entry.updatedAt).put("used", entry.lastUsedAt)
        .apply {
            entry.background?.image?.let { image ->
                put("image", image.id).put("imageWidth", image.width).put("imageHeight", image.height)
            }
        }
        .put("left", region.left.toDouble()).put("top", region.top.toDouble())
        .put("right", region.right.toDouble()).put("bottom", region.bottom.toDouble())
        .put("aspect", style.size.visualAspect).put("background", style.background)
        .put("textScaleByLongEdge", style.textScaleByLongEdge)
        .put("nickname", style.nickname).put("body", style.bodyColor)
        .put("nicknameFormat", style.text.nicknameFormat.toFlags())
        .put("messageFormat", style.text.messageFormat.toFlags()).put("face", style.typeface.name).put("font", style.font)
        .put("row", style.row).put("visible", style.visible).put("animation", style.animationMs)
        .put("videoRegion", JSONObject()
            .put("left", style.videoRegion.left.toDouble()).put("top", style.videoRegion.top.toDouble())
            .put("right", style.videoRegion.right.toDouble()).put("bottom", style.videoRegion.bottom.toDouble()))
        .put("videoFit", style.videoFitMode.name)
}

/** V2 只保存比例。这里的尺寸仅供模板管理预览，工作台按项目档位决定实际分辨率。 */
private fun previewSize(aspect: String): VideoFrameSize {
    visualSize(aspect, 720)?.let { return it }
    val sides = aspect.split(':').map { it.toInt() }
    require(sides.size == 2 && sides.all { it in 1..VideoFrameSize.MAX_SIDE })
    // 自定义约分比例使用偶数倍保证双边均合法，同时避免与精确的 854×480 特例混淆。
    val step = sides.min() * 2
    val upper = VideoFrameSize.MAX_SIDE / (sides.max() * 2)
    val preferred = (720f / step).roundToInt().coerceAtLeast(1)
    val start = minOf(upper, preferred)
    return requireNotNull((start downTo 1).firstNotNullOfOrNull { multiple ->
        visualSize(aspect, step * multiple)?.takeIf { it.visualAspect == aspect }
    })
}

/** 未标记版本的旧记录仍解码原始项目字段。所有应用入口统一只提取视觉字段。 */
internal fun decodeTemplate(record: JSONObject): CustomVideoTemplate {
    val version = if (record.has("version")) record.getInt("version") else 1
    check(version in 1..2) { "无法读取此版本的模板" }
    val legacy = version == 1
    val name = record.getString("name")
    val region = NormalizedRect(record.getDouble("left").toFloat(), record.getDouble("top").toFloat(),
        record.getDouble("right").toFloat(), record.getDouble("bottom").toFloat())
    val image = if (legacy || record.has("image") || record.has("imageWidth") || record.has("imageHeight")) {
        BackgroundImage(record.getString("image"), record.getInt("imageWidth"), record.getInt("imageHeight"))
    } else null
    val font = CommentFont.entries.firstOrNull { it.name == record.optString("face") } ?: CommentFont.SansSerif
    val style = VideoStyle(
        size = if (legacy) requireNotNull(VideoFrameSize.restore(record.getString("size"), null))
            else previewSize(record.getString("aspect")),
        background = record.optInt("background", VideoStyle.GREEN),
        row = record.getInt("row"),
        visible = record.getInt("visible"), animationMs = record.getInt("animation"),
        offsetMs = if (legacy) record.getInt("offset") else 0,
        durationMs = if (legacy) record.getInt("duration") else 0,
        text = DanmuTextStyle(
            fontSizePx = record.getInt("font"), nicknameColor = record.getInt("nickname"),
            messageColor = record.optInt("body", VideoStyle.DEFAULT_BODY_COLOR), family = font,
            nicknameFormat = record.optInt("nicknameFormat", -1).toTextFormat(TextFormat.NicknameDefault),
            messageFormat = record.optInt("messageFormat", -1).toTextFormat(TextFormat()),
        ),
        customBackground = image?.let { CustomBackground(it, region, name) },
        solidRegion = if (image == null) region else NormalizedRect.Full,
        textScaleByLongEdge = if (legacy || !record.has("textScaleByLongEdge")) null
            else record.getBoolean("textScaleByLongEdge"),
        videoRegion = record.optJSONObject("videoRegion")?.let {
            NormalizedRect.fromEdges(it.optDouble("left").toFloat(), it.optDouble("top").toFloat(),
                it.optDouble("right").toFloat(), it.optDouble("bottom").toFloat(), allowOverflow = true)
        } ?: NormalizedRect.Full,
        videoFitMode = VideoFitMode.entries.firstOrNull { it.name == record.optString("videoFit") }
            ?: VideoFitMode.Fit,
        videoKeepAudio = !legacy || record.optBoolean("videoAudio", true),
    )
    return CustomVideoTemplate(record.getString("id"), name, style, record.getLong("created"),
        record.getLong("updated"), record.optLong("used").takeIf { it > 0 })
}
