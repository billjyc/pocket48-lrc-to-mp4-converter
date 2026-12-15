package com.pockt48.lrc_to_cc_video.domain.model

/** 整份 VERIFIED Registry 的版本属性，不是单条记录的字段。 */
internal data class RegistryVersion(
    val schemaVersion: Int,
    val contentHash: String,
)
