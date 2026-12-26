package com.pockt48.lrc_to_cc_video.ui.settings

import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize

/** 设置首页与画面预览共用的规格摘要。 */
internal data class DefaultPictureSummary(
    val aspectLabel: String,
    val resolutionLabel: String,
    val customSizeLabel: String?,
)

internal fun defaultPictureSummary(defaults: ProjectDefaults): DefaultPictureSummary {
    val size = defaults.size
    val custom = size !is VideoSize
    return DefaultPictureSummary(
        aspectLabel = size.aspectLabel,
        resolutionLabel = if (custom) CUSTOM_RESOLUTION else size.toString(),
        customSizeLabel = if (custom) "${size.width}×${size.height}" else null,
    )
}

private const val CUSTOM_RESOLUTION = "自定义"
