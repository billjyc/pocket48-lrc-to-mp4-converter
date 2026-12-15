package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult
import com.pockt48.lrc_to_cc_video.domain.registry.RegistrySnapshotBuilder

/**
 * 内置 VERIFIED Registry 一致不可变快照。
 * [version] 是整份 Registry 的属性，单条 [VerifiedOutputRecord] 不冗余存储版本。
 *
 * 正式构建入口为 [build]：校验、规范化、序列化、哈希与发布一次性完成；
 * 验证失败不发布快照、不生成可用版本。
 */
internal data class VerifiedOutputRegistry(
    val version: RegistryVersion,
    val records: List<VerifiedOutputRecord> = emptyList(),
) {
    companion object {
        fun build(schemaVersion: Int, records: List<VerifiedOutputRecord>): RegistryBuildResult =
            RegistrySnapshotBuilder.build(schemaVersion, records)
    }
}
