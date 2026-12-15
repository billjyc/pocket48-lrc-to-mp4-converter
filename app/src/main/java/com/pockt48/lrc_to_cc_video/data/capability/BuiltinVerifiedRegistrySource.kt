package com.pockt48.lrc_to_cc_video.data.capability

import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult

/** 不可变 Registry 快照来源实现。 */
internal class ImmutableRegistryVersionSource(
    override val currentSnapshot: VerifiedOutputRegistry,
) : RegistryVersionSource

/**
 * 正式内置 Registry 数据源。
 * 当前没有经过人工审核的 VERIFIED 记录，使用合法空 Registry（经正式构建入口生成版本与哈希）。
 * 构建失败直接抛出，不使用空 Registry 或假版本掩盖错误；黄金测试向量不得写入正式 Registry。
 */
internal object BuiltinVerifiedRegistrySource {
    const val SCHEMA_VERSION = 1

    fun builtIn(): RegistryVersionSource = from(VerifiedOutputRegistry.build(SCHEMA_VERSION, emptyList()))

    fun from(result: RegistryBuildResult): RegistryVersionSource = when (result) {
        is RegistryBuildResult.Success -> ImmutableRegistryVersionSource(result.registry)
        is RegistryBuildResult.Failure -> error("正式 Registry 构建失败，不发布快照: ${result.reason}")
    }
}
