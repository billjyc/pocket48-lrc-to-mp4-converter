package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult
import com.pockt48.lrc_to_cc_video.domain.registry.RegistrySnapshotBuilder
import com.pockt48.lrc_to_cc_video.domain.registry.RegistrySnapshotPreparation
import java.util.Collections

/**
 * 内置 VERIFIED Registry 一致不可变快照。
 * [version] 是整份 Registry 的属性，单条 [VerifiedOutputRecord] 不冗余存储版本。
 *
 * - 唯一正式构建入口为 [build]：校验、规范化、排序、序列化、哈希与发布一次性完成；
 *   验证失败不发布快照、不生成可用版本。
 * - 私有构造器且非 data class：不存在直接构造或 `copy` 替换 records 保留原 contentHash 的路径。
 * - [records] 及其嵌套 `avcEncoders` 均为防御性深拷贝 + 不可变集合，发布后不能修改。
 */
internal class VerifiedOutputRegistry private constructor(
    val version: RegistryVersion,
    records: List<VerifiedOutputRecord>,
) {
    val records: List<VerifiedOutputRecord> = immutableRecords(records)

    override fun equals(other: Any?): Boolean =
        other is VerifiedOutputRegistry && version == other.version && records == other.records

    override fun hashCode(): Int = 31 * version.hashCode() + records.hashCode()

    override fun toString(): String = "VerifiedOutputRegistry(version=$version, records=$records)"

    companion object {
        fun build(schemaVersion: Int, records: List<VerifiedOutputRecord>): RegistryBuildResult =
            when (val prepared = RegistrySnapshotBuilder.prepare(schemaVersion, records)) {
                is RegistrySnapshotPreparation.Ready ->
                    RegistryBuildResult.Success(VerifiedOutputRegistry(prepared.version, prepared.records))
                is RegistrySnapshotPreparation.Invalid ->
                    RegistryBuildResult.Failure(prepared.reason)
            }

        private fun immutableRecords(records: List<VerifiedOutputRecord>): List<VerifiedOutputRecord> =
            Collections.unmodifiableList(records.map(::snapshotRecord))

        private fun snapshotRecord(record: VerifiedOutputRecord): VerifiedOutputRecord = record.copy(
            device = record.device.copy(),
            environment = record.environment.copy(
                avcEncoders = Collections.unmodifiableList(record.environment.avcEncoders.map { it.copy() }),
            ),
            encoder = record.encoder.copy(),
            spec = record.spec.copy(),
        )
    }
}
