package com.pockt48.lrc_to_cc_video.data.settings

import com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSelection
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * 草稿清单 v1/v2 的纯规则：版本升级、片段编解码、旧无 ID 派生与索引元数据提取。
 * 保持无 Android 依赖，供 JVM 单元测试覆盖迁移边界。
 */
internal object ProjectDraftRecordRules {
    const val LEGACY_VERSION = 1
    const val CURRENT_VERSION = 2

    fun revision(record: JSONObject): Long {
        val revision = record.optLong("revision", 0L)
        require(revision >= 0L) { "草稿版本号无效" }
        return revision
    }

    /** 旧草稿没有 videoSelection 字段或值未知时按自动关联兼容，不破坏现有项目。 */
    fun videoSelection(record: JSONObject): VideoSelection =
        VideoSelection.fromWire(record.optString("videoSelection").takeIf(String::isNotBlank))
            ?: VideoSelection.Automatic

    fun storeVideoSelection(record: JSONObject, selection: VideoSelection) {
        if (selection == VideoSelection.Automatic) {
            record.remove("videoSelection")
        } else {
            record.put("videoSelection", selection.wire)
        }
    }

    fun encodeClips(clips: List<ProjectClip>): JSONArray = JSONArray().apply {
        clips.forEach { clip ->
            put(JSONObject().apply {
                put("id", clip.id)
                put("title", clip.title)
                put("range", JSONObject().apply {
                    put("startUs", clip.range.startUs)
                    put("endUs", clip.range.endUs ?: error("片段必须包含结束时间"))
                    put("keepContext", clip.range.keepContext)
                })
                put("selected", clip.selected)
                clip.assetId?.let { put("assetId", it) }
                clip.fingerprint?.let { put("fingerprint", it) }
                clip.recommendationRef?.let { put("recommendationRef", it) }
                put("origin", clip.origin.wire)
                clip.originalRange?.let { original ->
                    original.endUs?.let { originalEnd ->
                        put("originalRange", JSONObject().apply {
                            put("startUs", original.startUs)
                            put("endUs", originalEnd)
                            put("keepContext", original.keepContext)
                        })
                    }
                }
                clip.sourceResultVersion?.let { put("sourceResultVersion", it) }
            })
        }
    }

    fun decodeClips(value: JSONArray?): List<ProjectClip> {
        if (value == null) return emptyList()
        val ids = HashSet<String>()
        return List(value.length()) { index ->
            val item = value.getJSONObject(index)
            val id = item.getString("id")
            require(id.isNotBlank() && ids.add(id)) { "片段 ID 为空或重复" }
            val range = item.getJSONObject("range")
            val startUs = range.getLong("startUs")
            val endUs = range.getLong("endUs")
            require(startUs >= 0L && endUs > startUs) { "片段区间无效" }
            val recommendationRef = item.optString("recommendationRef").takeIf { it.isNotBlank() }
            val origin = ClipOrigin.fromWire(item.optString("origin").takeIf { it.isNotBlank() })
                ?: if (recommendationRef != null) ClipOrigin.AiHighlight else ClipOrigin.Manual
            val isAi = origin == ClipOrigin.AiHighlight
            val originalRange = if (!isAi) null else item.optJSONObject("originalRange")?.let { original ->
                val originalStart = original.optLong("startUs", -1L)
                val originalEnd = original.optLong("endUs", -1L)
                // 可选审计字段损坏时安全忽略，不丢弃整个片段。
                if (originalStart >= 0L && originalEnd > originalStart) {
                    ExportRange(originalStart, originalEnd, original.optBoolean("keepContext", true))
                } else null
            }
            val sourceResultVersion = if (!isAi) null else {
                item.optLong("sourceResultVersion", -1L).takeIf { it >= 0L }
            }
            ProjectClip(
                id = id,
                title = item.getString("title"),
                range = ExportRange(startUs, endUs, range.optBoolean("keepContext", true)),
                selected = item.optBoolean("selected", true),
                assetId = item.optString("assetId").takeIf { it.isNotBlank() },
                fingerprint = item.optString("fingerprint").takeIf { it.isNotBlank() },
                recommendationRef = if (isAi) recommendationRef else null,
                origin = if (isAi) ClipOrigin.AiHighlight else ClipOrigin.Manual,
                originalRange = originalRange,
                sourceResultVersion = sourceResultVersion,
            )
        }
    }

    /**
     * 将 v1 记录原样提升为 v2 结构：缺失 clips 为空、revision 为 0，
     * 保留样式、偏移、区间、原声、FPS、背景、播放位置与导出模式。
     */
    fun upgradeToV2(record: JSONObject): JSONObject = JSONObject(record.toString()).apply {
        put("version", CURRENT_VERSION)
        if (!has("revision")) put("revision", 0L)
        if (!has("clips")) put("clips", JSONArray())
    }

    /** 旧草稿没有稳定 ID 时，按来源派生确定性 UUID（不按名称合并同名项目）。 */
    fun resolvedId(record: JSONObject): String {
        val current = (record.opt("id") as? String)?.takeIf { it.isNotBlank() }
        if (current != null) return current
        val seed = sourceKey(record) ?: "active"
        return UUID.nameUUIDFromBytes("muke-legacy-project:$seed".toByteArray(Charsets.UTF_8)).toString()
    }

    fun sourceKey(record: JSONObject): String? = decodeSource(record)?.let(::sourceKey)

    fun sourceKey(source: CommentSource): String = when (source) {
        is CommentSource.Link -> "link:${source.address}"
        is CommentSource.File -> "file:${source.uri}"
        is CommentSource.VideoProject -> "video:${source.projectId}"
    }

    fun decodeSource(record: JSONObject): CommentSource? {
        val value = record.optString("source").takeIf(String::isNotBlank) ?: return null
        return when (record.optString("sourceType")) {
            "file" -> CommentSource.File(value)
            "link" -> CommentSource.Link(value)
            "video" -> CommentSource.VideoProject(value)
            else -> null
        }
    }

    /** 从清单提取最近项目索引元数据；不解析 LRC 或读取背景图片。 */
    fun recentEntry(record: JSONObject, id: String = resolvedId(record)): RecentImport? {
        val source = decodeSource(record) ?: run {
            if (record.videoSourceId() == null) return null
            CommentSource.VideoProject(id)
        }
        val style = record.optJSONObject("style")
        val size = style?.optString("size")?.let { VideoFrameSize.restore(it, null) }
        val replay = record.optJSONObject("replay")
        return RecentImport(
            name = record.optString("name"),
            source = source,
            aspectLabel = size?.aspectLabel,
            title = replay?.optString("title")?.takeIf(String::isNotBlank),
            streamerName = replay?.optString("streamerName")?.takeIf(String::isNotBlank),
            startedAtMs = replay?.optLong("startedAtMs", 0L)?.takeIf { it > 0 },
            projectId = id,
        )
    }

    /** 片段编辑冲突重放规则：目标片段在最新草稿中完全未变才允许重放。 */
    fun clipUnchanged(latest: List<ProjectClip>, target: ProjectClip): Boolean =
        com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules.clipUnchanged(latest, target)
}
