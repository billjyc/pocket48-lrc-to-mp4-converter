package com.pockt48.lrc_to_cc_video.domain.model

import java.io.File

/**
 * 回放 remux 的阶段进度。只描述「解封装 + 重新封装」的搬运过程，不涉及任何编码。
 *
 * [Remuxing.totalDurationUs] 为源媒体的标称时长，用于进度比例；源时间轴存在内容空洞时
 * 实际时长可能略大于该值，因此 [Remuxing.fraction] 由实现侧保证单调且不超过 1。
 */
internal sealed interface RemuxProgress {
    /** 探测源轨道、编码与时间戳边界。 */
    data object Probing : RemuxProgress

    /** 搬运已编码 sample。 */
    data class Remuxing(
        val processedDurationUs: Long,
        val totalDurationUs: Long,
    ) : RemuxProgress {
        val fraction: Float
            get() = if (totalDurationUs <= 0L) {
                0f
            } else {
                (processedDurationUs.toFloat() / totalDurationUs).coerceIn(0f, 1f)
            }
    }

    /** 校验输出 MP4 的轨道、时长与 sample 完整性。 */
    data object Verifying : RemuxProgress
}

/** remux 输出轨道摘要。 */
internal data class RemuxTrack(
    val mime: String,
    val sampleCount: Int,
    val durationUs: Long,
)

/** remux 成功结果。只有校验通过并发布最终文件后才返回。 */
internal data class RemuxResult(
    val output: File,
    val durationUs: Long,
    val outputBytes: Long,
    val elapsedMs: Long,
    val tracks: List<RemuxTrack>,
)

/** remux 失败（源不可读、编码不支持、FFmpeg 执行失败、输出校验不通过等）。 */
internal class RemuxException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
