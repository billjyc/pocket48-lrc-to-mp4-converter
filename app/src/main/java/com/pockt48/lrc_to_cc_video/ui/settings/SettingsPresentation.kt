package com.pockt48.lrc_to_cc_video.ui.settings

import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize

/** UX-06：默认导出设置页只读展示的默认画面规格摘要（唯一来源 ProjectDefaults.size）。 */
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
