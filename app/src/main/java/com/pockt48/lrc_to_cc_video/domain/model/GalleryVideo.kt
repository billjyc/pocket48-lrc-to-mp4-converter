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
) {
    val aspectRatio get() = if (width > 0 && height > 0) width.toFloat() / height else 8f / 3f
}
