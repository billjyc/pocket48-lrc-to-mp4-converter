package com.pockt48.lrc_to_cc_video.domain.model

/** AVC 编码器身份。当前仅两字段，均为身份字段，未经批准不得扩展。 */
internal data class EncoderIdentity(
    val codecName: String,
    val hardwareAccelerated: Boolean,
)
