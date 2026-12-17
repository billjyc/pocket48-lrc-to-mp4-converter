package com.pockt48.lrc_to_cc_video.domain.ai.model

import java.util.UUID

/**
 * 离线演示弹幕快照。仅用于 Debug Fake 链路，界面必须标明为模拟数据，
 * 不代表真实直播弹幕，也不上传到服务端。
 */
internal data class AiDanmakuSnapshot(
    val label: String,
    val danmaku: AiDanmaku.Inline,
)

/**
 * AI-02 运行时开关与可控节奏。
 *
 * - [fakeMode] 仅在 Debug 构建（BuildConfig.AI_USE_FAKE）为 true，正式构建固定关闭；
 * - [productionEnabled] 独立正式服务门禁（BuildConfig.AI_PRODUCTION_ENABLED），默认关闭；
 * - [serviceEnabled] 仅 Fake 或正式门禁开启时为 true，否则入口、ViewModel 与网络边界均拒绝真实调用；
 * - [danmakuSnapshot] 在 Fake 模式下提供示例弹幕，正式构建为 null（待真实 LRC 快照接入）；
 * - [fakeCloudStageDelayMs] 只影响 Fake 云任务阶段展示节奏；
 * - [newOperationId] 用于幂等操作键生成，测试可注入固定序列。
 */
internal data class AiRuntimeConfig(
    val fakeMode: Boolean = false,
    val productionEnabled: Boolean = false,
    val danmakuSnapshot: AiDanmakuSnapshot? = null,
    val fakeCloudStageDelayMs: Long = 700L,
    val newOperationId: () -> String = { UUID.randomUUID().toString() },
) {
    val serviceEnabled: Boolean get() = fakeMode || productionEnabled
}
