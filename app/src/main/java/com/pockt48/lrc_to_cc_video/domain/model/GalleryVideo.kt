package com.pockt48.lrc_to_cc_video.domain.model

internal data class GalleryVideo(
    val uri: String,
    val name: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val folder: String,
    val createdAtMs: Long,
    val displayName: String? = null,
    val available: Boolean = true,
    val modifiedAtMs: Long = 0,
    val frameRate: Float? = null,
    val background: ExportBackground? = null,
) {
    val title get() = displayName ?: when {
        name.startsWith("直播弹幕-") && createdAtMs > 0 -> "直播弹幕"
        name.startsWith("幕刻_") -> "幕刻作品"
        else -> name
    }
    val aspectRatio get() = if (width > 0 && height > 0) width.toFloat() / height else 8f / 3f
}
