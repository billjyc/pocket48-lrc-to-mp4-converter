package com.pockt48.lrc_to_cc_video.debug.bootstrap

import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * 仅 debug 构建可访问的独立 Bootstrap 验证入口。
 *
 * 只暴露环境采集、声明能力查询、FFmpeg 适配与 Registry 只读快照；不暴露或修改生产导出门禁、
 * 警告确认、Registry 写入或生产编码器捕获。release 包不包含该入口。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DebugBootstrapEntryPoint {
    fun deviceEnvironmentCollector(): DeviceEnvironmentCollector
    fun declarationCapabilityQuery(): DeclarationCapabilityQuery
    fun ffmpegEngine(): FfmpegEngine
    fun registryVersionSource(): RegistryVersionSource
}
