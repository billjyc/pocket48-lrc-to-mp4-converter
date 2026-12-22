package com.pockt48.lrc_to_cc_video.debug

import com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession
import com.pockt48.lrc_to_cc_video.data.settings.ExportEngineSwitch
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.policy.ExportWarningAuthority
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * 仅 debug 构建可用的导出调试入口。
 *
 * androidTest 源集不参与 Hilt 的聚合处理，`@EntryPoint` 声明在测试源集里不会被生成实现，
 * 因此统一放在 debug 源集，供调试接收器与端到端测试复用；release 包不包含该接口。
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DebugExportEntryPoint {
    fun exportRepository(): ExportRepository
    fun engineSwitch(): ExportEngineSwitch
    fun exportWarningAuthority(): ExportWarningAuthority
    fun videoAssets(): VideoAssets
    fun aiClipExports(): AiClipExports
    fun exportForegroundSession(): ExportForegroundSession
}
