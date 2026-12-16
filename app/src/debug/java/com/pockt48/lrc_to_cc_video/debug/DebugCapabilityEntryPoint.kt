package com.pockt48.lrc_to_cc_video.debug

import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** 仅 debug 构建可用：通过真实 Hilt 容器获取能力查询相关依赖（供 instrumentation 验证单例与共享缓存）。 */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DebugCapabilityEntryPoint {
    fun capabilityQueryCoordinator(): CapabilityQueryCoordinator
    fun registryVersionSource(): RegistryVersionSource
    fun deviceEnvironmentCollector(): DeviceEnvironmentCollector
    fun declarationCapabilityQuery(): DeclarationCapabilityQuery
}
