package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec

/** 设备声明能力查询（针对精确的 width/height/fps）。 */
internal interface DeclarationCapabilityQuery {
    suspend fun query(spec: OutputSpec): CapabilityQueryResult

    /** 仅用于编辑时选取画布尺寸，不提供编码器身份或导出授权。 */
    suspend fun supportsCanvasSize(spec: OutputSpec): Boolean =
        query(spec) is CapabilityQueryResult.Supported
}

/** 设备环境采集（DeviceIdentity + EnvironmentResolution）。 */
internal interface DeviceEnvironmentCollector {
    suspend fun collect(): DeviceEnvironmentCollection
}
