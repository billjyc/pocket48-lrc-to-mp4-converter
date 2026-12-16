package com.pockt48.lrc_to_cc_video.di

import com.pockt48.lrc_to_cc_video.data.capability.AndroidDeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.data.capability.AndroidEnvironmentCollector
import com.pockt48.lrc_to_cc_video.data.capability.BuiltinVerifiedRegistrySource
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.policy.ExportWarningAuthority
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

@Module
@InstallIn(SingletonComponent::class)
internal abstract class CapabilityModule {

    @Binds
    abstract fun declarationCapabilityQuery(implementation: AndroidDeclarationCapabilityQuery): DeclarationCapabilityQuery

    @Binds
    abstract fun deviceEnvironmentCollector(implementation: AndroidEnvironmentCollector): DeviceEnvironmentCollector

    companion object {
        /** 能力查询/环境采集专用后台调度器，避免在注入的串行/主线程调度器上执行 MediaCodec 枚举。 */
        @Provides
        @Singleton
        @Named("capability")
        fun capabilityDispatcher(): CoroutineDispatcher = Dispatchers.IO

        /** 正式内置 Registry 快照来源（当前为合法空 Registry，经正式构建入口生成版本）。 */
        @Provides
        @Singleton
        fun registryVersionSource(): RegistryVersionSource = BuiltinVerifiedRegistrySource.builtIn()

        /** 警告确认令牌持有者：ViewModel 确认后签发，执行层校验并消费。 */
        @Provides
        @Singleton
        fun exportWarningAuthority(): ExportWarningAuthority = ExportWarningAuthority()

        /**
         * 单一协调器实例：内部 Mutex、请求令牌与两层缓存在进程内共享。
         * 缓存实例只在提供者内创建，不单独暴露给 Hilt，避免绕过协调器直接并发修改。
         */
        @Provides
        @Singleton
        fun capabilityQueryCoordinator(registryVersionSource: RegistryVersionSource): CapabilityQueryCoordinator =
            CapabilityQueryCoordinator(
                declarationCache = InMemoryDeclarationCache(),
                verificationCache = InMemoryVerificationCache(),
                registryVersionSource = registryVersionSource,
                tracker = RequestGenerationTracker(),
            )
    }
}
