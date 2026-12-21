package com.pockt48.lrc_to_cc_video.data.export

/**
 * 生产导出的编码器控制与身份捕获契约（不含 Media3 依赖，可在 JVM 单测中直接验证）。
 *
 * 与 B-02.5 Bootstrap 的「请求 / 实际 / 已验证」三层语义一致，但属于生产执行层：
 * - 路径 A（Allow，已验证）：[expectedCodecName] 非空，引擎必须限定该编码器，发布前核验实际身份一致；
 * - 路径 B（AllowWithWarning）：[expectedCodecName] 为 null，引擎受控选择默认编码器并记录实际身份，不认定 VERIFIED。
 */
internal data class ExportEncoderControl(
    val taskId: String,
    /** 已验证记录的期望编码器名；null 表示路径 B（只记录、不核验）。 */
    val expectedCodecName: String?,
    /** P2-01：编码期间前台准入闸门；未接入宿主或旧测试默认放行。 */
    val foregroundGate: ExportForegroundGate = ExportForegroundGate.Allow,
)

/** 一次导出实际使用的编码器身份，绑定唯一任务 ID。 */
internal data class ExportEncoderCapture(
    val taskId: String,
    val requestedCodecName: String?,
    val capturedVideoCodecName: String?,
    val capturedAudioCodecName: String?,
    val captureSource: String,
) {
    val captured get() = !capturedVideoCodecName.isNullOrBlank()
}

/**
 * 编码器身份核验（纯判定，不触发编码或发布）。
 *
 * 路径 A 必须捕获到实际编码器且与期望编码器一致；路径 B 只记录，不因无法捕获而失败。
 * 任何不满足路径 A 要求的情况都返回失败原因，由执行层 Fail Closed。
 */
internal object ExportEncoderVerification {
    fun verify(control: ExportEncoderControl, capture: ExportEncoderCapture): List<String> {
        val failures = mutableListOf<String>()
        if (capture.taskId != control.taskId) {
            failures += "encoder-capture-task-id-mismatch:${capture.taskId}:expected=${control.taskId}"
        }
        val expected = control.expectedCodecName
        if (expected != null) {
            val captured = capture.capturedVideoCodecName
            when {
                captured == null -> failures += "actual-encoder-not-captured"
                captured != expected -> failures += "actual-encoder-differs-from-expected:$captured:expected=$expected"
            }
        }
        return failures
    }
}
