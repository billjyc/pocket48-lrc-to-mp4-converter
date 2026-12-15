package com.pockt48.lrc_to_cc_video.domain.registry

import com.pockt48.lrc_to_cc_video.domain.model.RegistryVersion
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord

/**
 * Registry 快照的中间产物：仅由 [RegistrySnapshotBuilder.prepare] 生成，
 * 由 `VerifiedOutputRegistry.build` 在私有构造器中发布为正式快照。
 */
internal sealed interface RegistrySnapshotPreparation {
    data class Ready(
        val version: RegistryVersion,
        val records: List<VerifiedOutputRecord>,
    ) : RegistrySnapshotPreparation

    data class Invalid(val reason: String) : RegistrySnapshotPreparation
}
