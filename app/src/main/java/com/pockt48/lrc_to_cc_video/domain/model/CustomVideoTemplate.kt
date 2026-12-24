package com.pockt48.lrc_to_cc_video.domain.model

internal data class BackgroundImage(val id: String, val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0)
    }

    fun fit(size: VideoFrameSize) = PictureBounds.fit(width, height, size.width.toFloat(), size.height.toFloat())
}

internal data class CustomBackground(
    val image: BackgroundImage,
    val region: NormalizedRect = NormalizedRect.Default,
    val name: String? = null,
)

internal data class CustomVideoTemplate(
    val id: String,
    val name: String,
    val style: VideoStyle,
    val createdAt: Long,
    val updatedAt: Long,
    val lastUsedAt: Long? = null,
    val missingImage: Boolean = false,
) {
    val background: CustomBackground? get() = style.customBackground
}
