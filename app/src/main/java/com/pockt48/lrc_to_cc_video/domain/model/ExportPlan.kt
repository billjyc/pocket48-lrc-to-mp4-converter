package com.pockt48.lrc_to_cc_video.domain.model

internal data class ExportPlan(
    val timeline: List<Comment>,
    val style: VideoStyle,
    val clip: ExportClip,
    val projectName: String? = null,
    val fullProject: Boolean = true,
    val outputFolder: String = OutputPreferences.DefaultFolder,
    /** 合成素材；纯弹幕导出为 null。 */
    val video: VideoAsset? = null,
    val mode: ExportMode = ExportMode.defaultFor(video),
    /** 项目帧率是否被授权用于导出（非法历史 FPS 的兼容回落不得作为导出许可）。 */
    val frameRateAuthorized: Boolean = true,
    /** 用户警告确认令牌（与计划内容/授权上下文绑定；AllowWithWarning 执行前必须有效）。 */
    val warningConfirmationToken: String? = null,
    /** 显式输出文件名（AI 高光片段等）；null 时沿用默认「幕刻_时间戳_UUID」命名。 */
    val outputName: String? = null,
    /** 多片段合并导出计划；非 null 时由 Media3 引擎按片段顺序单次编码输出。 */
    val concatenation: ConcatenatedPlan? = null,
    /** 调用方预先分配的任务标识；批量导出在提交前持久化该标识以建立稳定关联。 */
    val requestId: String? = null,
    /** 批量导出批次/片段归属，供导出日志与恢复对账使用；普通导出为 null。 */
    val batchId: String? = null,
    val itemId: String? = null,
    val projectId: String? = null,
    /** D3-01 前台导出运行身份；单次导出自动申请，批量/合并/AI 队列复用整批同一运行。 */
    val foregroundRunId: String? = null,
    /** D3 Review P1-01 持久化来源身份；用于 Journal 与任务中心去重/账号隔离，普通导出为 Single。 */
    val source: ExportSource = ExportSource.Single,
) {
    init {
        require(mode.allowedFor(video)) { "缺少可用的视频素材，无法导出完整合成" }
        // 首版合成只交付 SDR H.264/AAC，其余格式必须显式拒绝，不能静默转码或降级。
        if (mode == ExportMode.Composition) {
            val asset = requireNotNull(video)
            require(asset.metadata.supportedForComposition) { "该素材不是 SDR H.264/AAC，暂不支持完整合成" }
        }
    }

    constructor(timeline: List<Comment>, style: VideoStyle, durationMs: Long, projectName: String? = null) :
        this(timeline, style, ExportClip(0, durationMs * 1_000, true), projectName)

    val composition get() = mode == ExportMode.Composition

    val concatenated get() = concatenation != null

    /** 成片实际音轨，与 [CompositionPlan] 的 AAC 直通判定保持一致。 */
    val audio: ExportAudioTrack
        get() = when {
            mode == ExportMode.PureDanmu -> ExportAudioTrack.PureDanmu
            video?.metadata?.hasAudio == true && style.videoKeepAudio -> ExportAudioTrack.Original
            else -> ExportAudioTrack.NoTrack
        }

    val durationMs get() = (clip.durationUs + 999) / 1_000
    val frameRateFps get() = clip.frameRateFps
    val frameCount get() = clip.frameCount
    val presentationEndUs get() = clip.presentationEndUs

    fun presentationTimeUs(frameIndex: Long): Long = clip.outputPtsUs(frameIndex)
}
