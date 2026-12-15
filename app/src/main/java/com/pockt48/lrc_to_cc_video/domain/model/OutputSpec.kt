package com.pockt48.lrc_to_cc_video.domain.model

/** 输出规格：分辨率与项目级帧率。 */
internal data class OutputSpec(
    val width: Int,
    val height: Int,
    val fps: Int,
)
