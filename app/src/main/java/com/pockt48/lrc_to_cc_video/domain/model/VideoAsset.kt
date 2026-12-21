package com.pockt48.lrc_to_cc_video.domain.model

import java.security.MessageDigest
import java.util.Locale

/**
 * 本地视频素材。草稿仅保存 [id] 引用，素材本身由登记表独立管理；
 * 模板不保存任何视频 URI。
 */
internal data class VideoAsset(
    val id: String,
    val fingerprint: String,
    val access: VideoAssetAccess,
    val metadata: VideoMetadata,
    val version: Int = 1,
    /**
     * 来源标识。回放下载为 `replay:<liveId>`，配合 [version] 表达同一场回放的多次下载；
     * 相册导入为 null。
     */
    val sourceId: String? = null,
) {
    val available get() = access !is VideoAssetAccess.Unavailable

    /**
     * 播放器素材身份：同一 [id] 的素材在重新关联/重新授权后，版本、指纹或访问方式任一变化
     * 都必须视为新素材重新加载。Compose 绑定与播放器实现共用此口径，避免身份判断不一致。
     */
    internal val playbackKey: String
        get() {
            val accessKey = when (val value = access) {
                is VideoAssetAccess.Uri -> "uri:${value.uri}"
                is VideoAssetAccess.File -> "file:${value.path}"
                VideoAssetAccess.Unavailable -> "unavailable"
            }
            return "$id:$version:$fingerprint:$accessKey"
        }
}

/** 素材访问方式：优先引用相册 URI，必要时使用私有副本。 */
internal sealed interface VideoAssetAccess {
    /** 相册内容 URI（已持久授权或长期 MediaStore URI）。 */
    data class Uri(val uri: String) : VideoAssetAccess

    /** 私有副本绝对路径，仅在无法引用时降级使用。 */
    data class File(val path: String) : VideoAssetAccess

    /** 失效：权限撤销、文件删除或云端未下载，需重新授权。 */
    data object Unavailable : VideoAssetAccess
}

/** 一次素材导入后读取到的真实元数据。 */
internal data class VideoMetadata(
    val displayName: String,
    val durationUs: Long,
    val rotationDegrees: Int,
    /** 按旋转交换后的可播放宽。 */
    val displayWidth: Int,
    /** 按旋转交换后的可播放高。 */
    val displayHeight: Int,
    /** VFR 时可能为估算值或 null。 */
    val frameRate: Float?,
    val containerMime: String?,
    val videoMime: String?,
    /** 无音轨时为 null。 */
    val audioMime: String?,
    val hasAudio: Boolean,
    val sizeBytes: Long,
    val hdr: Boolean,
    val seekable: Boolean,
    val modifiedMs: Long,
    /**
     * 用于素材指纹的时长（展示时长修正前从 MediaMetadataRetriever 读取的值）。
     * 仅用于保持旧草稿重新关联/重复导入时的指纹兼容，不作为编辑或导出边界。
     * 旧记录无此字段时回退为 [durationUs]。
     */
    val fingerprintDurationUs: Long = durationUs,
) {
    /** 首版合成仅验证 SDR H.264/AAC；其他格式允许导入但提示「合成支持待验证」。 */
    val supportedForComposition: Boolean
        get() = !hdr && (videoMime == null || videoMime == MIME_VIDEO_AVC) &&
            (audioMime == null || audioMime == MIME_AUDIO_AAC)

    companion object {
        const val MIME_VIDEO_AVC = "video/avc"
        const val MIME_AUDIO_AAC = "audio/mp4a-latm"
    }
}

/** 元数据指纹：用于检测本地文件是否发生变化，不是内容哈希。 */
internal object VideoFingerprint {
    private const val LENGTH = 32

    fun of(
        displayName: String,
        sizeBytes: Long,
        modifiedMs: Long,
        durationUs: Long,
        displayWidth: Int,
        displayHeight: Int,
    ): String {
        val raw = "$displayName|$sizeBytes|$modifiedMs|$durationUs|$displayWidth|$displayHeight"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> (byte.toInt() and 0xFF).toString(16).padStart(2, '0') }
            .take(LENGTH)
    }
}

/** 旋转 90/270 时可播放宽高互换。 */
internal fun displayedSize(width: Int, height: Int, rotationDegrees: Int): Pair<Int, Int> {
    val rotation = ((rotationDegrees % 360) + 360) % 360
    return if (rotation == 90 || rotation == 270) height to width else width to height
}

/** 人类可读的字节大小，例如 `128.0 MB`。 */
internal fun formatByteSize(bytes: Long): String {
    if (bytes < 1_024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1_024
    var index = 0
    while (value >= 1_024 && index < units.lastIndex) {
        value /= 1_024
        index++
    }
    return if (value >= 100) "${value.toInt()} ${units[index]}"
    else String.format(Locale.US, "%.1f %s", value, units[index])
}
