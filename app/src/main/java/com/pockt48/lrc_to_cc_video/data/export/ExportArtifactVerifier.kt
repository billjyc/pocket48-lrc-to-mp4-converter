package com.pockt48.lrc_to_cc_video.data.export

import android.media.MediaExtractor
import android.media.MediaFormat
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import java.io.File
import java.nio.ByteBuffer
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** CFR/VFR 产品语义与帧率容差阈值按冻结契约保持 PENDING，本层不自行设定阈值。 */
internal const val FRAME_RATE_TOLERANCE_POLICY = "PENDING"

/**
 * 生产发布前产物验证（B-04 + 集中修复 #18/#12），复用 B-02.5 Bootstrap 已验证的机制：
 *
 * 1. [MediaExtractor] 容器/轨道/MIME/宽高/全 sample 扫描/音轨一致性检查；
 * 2. 视频 sample 与 PTS 结构化统计：平均 FPS、间隔分布、预期/实际帧数与缺帧观测、
 *    首尾 PTS、目标/实际时长（CFR/VFR 语义与帧率容差阈值保持 PENDING，只记录不判定）；
 * 3. 设备端 FFmpeg 完整解码 `-v error -xerror -i <file> -f null -`（非 `-c copy` 流复制）；
 * 4. 只对已冻结的确定性不变量 Fail Closed：容器结构、MIME/宽高、样本可读非空、
 *    PTS 重复/非单调、时长缺失或早于最后 sample、预期帧数不符（缺帧/多帧）；
 * 5. 任何容器/解码/超时/取消失败都 Fail Closed，只有全部通过才允许 [GalleryPublisher.publish]。
 *
 * Issue #12：完整解码不得仅凭退出码放行。通过 `-xerror` 让解码错误以非零退出码暴露，
 * 并同时检查 `-v error` 下捕获到的错误级日志（干净解码应为空），双保险避免可恢复解码错误被误放行。
 */
internal open class ExportArtifactVerifier @Inject constructor(
    private val ffmpeg: FfmpegEngine,
) {
    data class Result(
        val containerPassed: Boolean,
        val decodePassed: Boolean,
        val failures: List<String>,
        val returnCode: Int?,
        val decodeErrorLogs: List<String>,
        val ptsStats: PtsStats? = null,
        val timedOut: Boolean = false,
        val frameRateTolerancePolicy: String = FRAME_RATE_TOLERANCE_POLICY,
    ) {
        val passed: Boolean get() = containerPassed && decodePassed
    }

    open suspend fun verify(
        file: File,
        plan: ExportPlan,
        spec: OutputSpec,
        decodeTimeoutMs: Long? = null,
        onActivity: () -> Unit = {},
    ): Result {
        val container = inspectContainer(file, plan, spec, onActivity)
        val decode = decodeFully(file, decodeTimeoutMs, onActivity)
        val failures = container.failures + if (decode.passed) emptyList() else listOf(decode.failure)
        return Result(
            containerPassed = container.passed,
            decodePassed = decode.passed,
            failures = failures,
            returnCode = decode.returnCode,
            decodeErrorLogs = decode.errorLogs,
            ptsStats = container.ptsStats,
            timedOut = decode.timedOut,
        )
    }

    suspend fun inspectContainer(
        file: File,
        plan: ExportPlan,
        spec: OutputSpec,
        onActivity: () -> Unit = {},
    ): ContainerResult =
        withContext(Dispatchers.IO) {
            val expectedAudio = expectedAudio(plan)
            val expectedFrameCount = plan.frameCount
            val targetDurationUs = plan.clip.durationUs
            if (!file.isFile || file.length() <= 0L) {
                return@withContext ContainerResult(
                    passed = false,
                    failures = listOf("file-missing-or-empty"),
                    expectedFrameCount = expectedFrameCount,
                    targetDurationUs = targetDurationUs,
                )
            }
            val extractor = MediaExtractor()
            try {
                try {
                    extractor.setDataSource(file.absolutePath)
                } catch (error: Exception) {
                    return@withContext ContainerResult(
                        passed = false,
                        failures = listOf("container-open-failed"),
                        expectedFrameCount = expectedFrameCount,
                        targetDurationUs = targetDurationUs,
                    )
                }
                val failures = mutableListOf<String>()
                val videoTracks = mutableListOf<Int>()
                val audioTracks = mutableListOf<Int>()
                for (index in 0 until extractor.trackCount) {
                    val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
                    when {
                        mime.startsWith("video/") -> videoTracks += index
                        mime.startsWith("audio/") -> audioTracks += index
                    }
                }
                if (videoTracks.size != 1) failures += "video-track-count:${videoTracks.size}"

                var ptsStats: PtsStats? = null
                var actualDurationUs: Long? = null
                if (videoTracks.isNotEmpty()) {
                    val format = extractor.getTrackFormat(videoTracks.first())
                    val mime = format.getString(MediaFormat.KEY_MIME)
                    val width = format.optionalInt(MediaFormat.KEY_WIDTH)
                    val height = format.optionalInt(MediaFormat.KEY_HEIGHT)
                    val rotation = normalizeVideoRotation(format.optionalInt(MediaFormat.KEY_ROTATION) ?: 0)
                    val displayWidth = videoDisplayWidth(width, height, rotation)
                    val displayHeight = videoDisplayHeight(width, height, rotation)
                    val durationUs = format.optionalLong(MediaFormat.KEY_DURATION)
                    actualDurationUs = durationUs
                    if (mime != MediaFormat.MIMETYPE_VIDEO_AVC) failures += "video-mime-mismatch:$mime"
                    if (rotation % 90 != 0) failures += "video-rotation-invalid:$rotation"
                    // Media3 会把竖屏编码为横屏 coded 尺寸 + 90/270 旋转元数据（Issue #22），
                    // 以播放显示尺寸对照请求规格，仍严格校验尺寸门禁，不放宽为近似或任意方向。
                    if (displayWidth != spec.width) {
                        failures += "video-width-mismatch:${width ?: "missing"}:rotation=$rotation" +
                            ":display=${displayWidth ?: "missing"}:expected=${spec.width}"
                    }
                    if (displayHeight != spec.height) {
                        failures += "video-height-mismatch:${height ?: "missing"}:rotation=$rotation" +
                            ":display=${displayHeight ?: "missing"}:expected=${spec.height}"
                    }
                    if (durationUs == null || durationUs <= 0L) {
                        failures += "video-duration-missing"
                    }
                    try {
                        val scan = scanTrack(extractor, videoTracks.first(), onActivity)
                        if (scan.sampleCount == 0) failures += "video-samples-empty"
                        val stats = PtsInspector.inspect(
                            ptsUs = scan.ptsUs,
                            expectedFrameCount = expectedFrameCount,
                            targetDurationUs = targetDurationUs,
                            actualDurationUs = durationUs,
                        )
                        ptsStats = stats
                        if (stats.duplicateTimestampCount > 0) failures += "pts-duplicate-timestamps"
                        if (stats.nonMonotonicCount > 0) failures += "pts-non-monotonic"
                        val lastPts = stats.lastPtsUs
                        if (durationUs != null && durationUs > 0L && lastPts != null && durationUs < lastPts) {
                            failures += "video-duration-before-last-pts:$durationUs:lastPts=$lastPts"
                        }
                        // 预期帧数来自冻结的 ExportClip.frameCount，缺帧/多帧属于确定性不变量；
                        // 帧率/间隔/时长的偏差观测保持 PENDING，不在此判定阈值。
                        if (scan.sampleCount > 0 && scan.sampleCount.toLong() != expectedFrameCount) {
                            failures += "video-frame-count-mismatch:actual=${scan.sampleCount}" +
                                ":expected=$expectedFrameCount:missing=${stats.missingFrameCount}" +
                                ":extra=${stats.extraFrameCount}"
                        }
                    } catch (error: Exception) {
                        failures += "video-sample-read-failed:${error.message.orEmpty()}"
                    }
                }
                if (audioTracks.isNotEmpty()) {
                    try {
                        if (scanTrack(extractor, audioTracks.first(), onActivity).sampleCount == 0) {
                            failures += "audio-samples-empty"
                        }
                    } catch (error: Exception) {
                        failures += "audio-sample-read-failed:${error.message.orEmpty()}"
                    }
                }
                when (expectedAudio) {
                    ExpectedAudio.NONE -> if (audioTracks.isNotEmpty()) {
                        failures += "audio-track-count-mismatch:expected=0:actual=${audioTracks.size}"
                    }
                    ExpectedAudio.AAC -> if (audioTracks.size != 1) {
                        failures += "audio-track-count-mismatch:expected=1:actual=${audioTracks.size}"
                    } else if (extractor.getTrackFormat(audioTracks.first()).getString(MediaFormat.KEY_MIME) !=
                        MediaFormat.MIMETYPE_AUDIO_AAC
                    ) {
                        failures += "audio-mime-mismatch"
                    }
                }
                val stats = ptsStats
                val videoFormat = videoTracks.firstOrNull()?.let { extractor.getTrackFormat(it) }
                val codedWidth = videoFormat?.optionalInt(MediaFormat.KEY_WIDTH)
                val codedHeight = videoFormat?.optionalInt(MediaFormat.KEY_HEIGHT)
                val rotation = normalizeVideoRotation(videoFormat?.optionalInt(MediaFormat.KEY_ROTATION) ?: 0)
                ContainerResult(
                    passed = failures.isEmpty(),
                    failures = failures,
                    ptsStats = stats,
                    expectedFrameCount = expectedFrameCount,
                    targetDurationUs = targetDurationUs,
                    actualDurationUs = actualDurationUs,
                    actualFrameCount = stats?.actualFrameCount ?: 0L,
                    missingFrameCount = stats?.missingFrameCount,
                    extraFrameCount = stats?.extraFrameCount,
                    codedWidthPx = codedWidth,
                    codedHeightPx = codedHeight,
                    rotationDegrees = rotation,
                    displayWidthPx = videoDisplayWidth(codedWidth, codedHeight, rotation),
                    displayHeightPx = videoDisplayHeight(codedWidth, codedHeight, rotation),
                )
            } catch (error: Exception) {
                ContainerResult(
                    passed = false,
                    failures = listOf("container-inspection-failed:${error.message.orEmpty()}"),
                    expectedFrameCount = expectedFrameCount,
                    targetDurationUs = targetDurationUs,
                )
            } finally {
                extractor.release()
            }
        }

    private suspend fun decodeFully(
        file: File,
        timeoutMs: Long?,
        onActivity: () -> Unit,
    ): DecodeResult {
        // Issue #12：加入 -xerror，让解码错误以非零退出码暴露；同时检查 -v error 下捕获的错误级日志。
        val command = listOf("-v", "error", "-xerror", "-i", file.absolutePath, "-f", "null", "-")
        val startedAt = System.nanoTime()
        return try {
            val execute: suspend () -> FfmpegEngine.Outcome = {
                ffmpeg.execute(command, onProgress = { onActivity() })
            }
            val outcome = if (timeoutMs != null) {
                withTimeout(timeoutMs) { execute() }
            } else {
                execute()
            }
            DecodeResult(
                succeeded = outcome.succeeded,
                cancelled = outcome.cancelled,
                timedOut = false,
                returnCode = outcome.returnCodeValue,
                elapsedMs = outcome.elapsedMs,
                errorLogs = outcome.tailLogs.filter { it.isNotBlank() },
            )
        } catch (timeout: TimeoutCancellationException) {
            DecodeResult(
                succeeded = false,
                cancelled = false,
                timedOut = true,
                returnCode = null,
                elapsedMs = (System.nanoTime() - startedAt) / 1_000_000,
                errorLogs = listOf("decode-timeout:${timeoutMs}ms"),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            DecodeResult(
                succeeded = false,
                cancelled = false,
                timedOut = false,
                returnCode = null,
                elapsedMs = (System.nanoTime() - startedAt) / 1_000_000,
                errorLogs = listOf("decode-execution-error:${error.message.orEmpty()}"),
            )
        }
    }

    private data class TrackScan(val sampleCount: Int, val keyFrameCount: Int, val ptsUs: List<Long>)

    private fun scanTrack(
        extractor: MediaExtractor,
        trackIndex: Int,
        onActivity: () -> Unit = {},
    ): TrackScan {
        val buffer = ByteBuffer.allocateDirect(SAMPLE_BUFFER_BYTES)
        val pts = ArrayList<Long>()
        var keyFrames = 0
        var samples = 0
        extractor.selectTrack(trackIndex)
        try {
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val ptsUs = extractor.getSampleTime()
                if (ptsUs >= 0) {
                    pts += ptsUs
                    samples++
                    if (samples % ACTIVITY_REPORT_SAMPLES == 0) onActivity()
                    if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) keyFrames++
                }
                if (!extractor.advance()) break
            }
        } finally {
            extractor.unselectTrack(trackIndex)
        }
        return TrackScan(sampleCount = samples, keyFrameCount = keyFrames, ptsUs = pts)
    }

    private fun MediaFormat.optionalInt(key: String): Int? =
        if (containsKey(key)) getInteger(key) else null

    private fun MediaFormat.optionalLong(key: String): Long? =
        if (containsKey(key)) getLong(key) else null

    private enum class ExpectedAudio { NONE, AAC }

    private fun expectedAudio(plan: ExportPlan): ExpectedAudio = when (plan.audio) {
        ExportAudioTrack.Original -> ExpectedAudio.AAC
        ExportAudioTrack.NoTrack, ExportAudioTrack.PureDanmu -> ExpectedAudio.NONE
    }

    data class ContainerResult(
        val passed: Boolean,
        val failures: List<String>,
        val ptsStats: PtsStats? = null,
        val expectedFrameCount: Long? = null,
        val targetDurationUs: Long? = null,
        val actualDurationUs: Long? = null,
        val codedWidthPx: Int? = null,
        val codedHeightPx: Int? = null,
        val rotationDegrees: Int = 0,
        val displayWidthPx: Int? = null,
        val displayHeightPx: Int? = null,
        val actualFrameCount: Long = 0L,
        val missingFrameCount: Long? = null,
        val extraFrameCount: Long? = null,
        val frameRateTolerancePolicy: String = FRAME_RATE_TOLERANCE_POLICY,
    )

    data class DecodeResult(
        val succeeded: Boolean,
        val cancelled: Boolean,
        val timedOut: Boolean,
        val returnCode: Int?,
        val elapsedMs: Long,
        val errorLogs: List<String>,
    ) {
        val passed: Boolean get() = !timedOut && ExportDecodeEvaluator.passed(succeeded, cancelled, errorLogs)
        val failure: String get() = when {
            timedOut -> "ffmpeg-decode-timeout"
            cancelled -> "ffmpeg-decode-cancelled"
            errorLogs.isNotEmpty() -> "ffmpeg-decode-errors:${errorLogs.takeLast(3).joinToString(" | ")}"
            else -> "ffmpeg-decode-failed:return-code=$returnCode"
        }
    }

    data class PtsStats(
        val sampleCount: Int,
        val firstPtsUs: Long?,
        val lastPtsUs: Long?,
        val spanUs: Long,
        val averageFps: Double?,
        val minIntervalUs: Long?,
        val maxIntervalUs: Long?,
        val meanIntervalUs: Double?,
        val intervalDistributionUs: Map<Long, Int>,
        val duplicateTimestampCount: Int,
        val nonMonotonicCount: Int,
        val strictlyIncreasing: Boolean,
        val expectedFrameCount: Long?,
        val actualFrameCount: Long,
        val missingFrameCount: Long?,
        val extraFrameCount: Long?,
        val targetDurationUs: Long?,
        val actualDurationUs: Long?,
        val durationDeltaUs: Long?,
        /** CFR/VFR 产品语义与容差阈值按既有契约保持 PENDING，本阶段不定义通过阈值。 */
        val frameRateTolerancePolicy: String = FRAME_RATE_TOLERANCE_POLICY,
    )

    object PtsInspector {
        fun inspect(
            ptsUs: List<Long>,
            expectedFrameCount: Long? = null,
            targetDurationUs: Long? = null,
            actualDurationUs: Long? = null,
        ): PtsStats {
            val durationDeltaUs = if (targetDurationUs != null && actualDurationUs != null) {
                actualDurationUs - targetDurationUs
            } else {
                null
            }
            if (ptsUs.isEmpty()) {
                return PtsStats(
                    sampleCount = 0,
                    firstPtsUs = null,
                    lastPtsUs = null,
                    spanUs = 0,
                    averageFps = null,
                    minIntervalUs = null,
                    maxIntervalUs = null,
                    meanIntervalUs = null,
                    intervalDistributionUs = emptyMap(),
                    duplicateTimestampCount = 0,
                    nonMonotonicCount = 0,
                    strictlyIncreasing = false,
                    expectedFrameCount = expectedFrameCount,
                    actualFrameCount = 0L,
                    missingFrameCount = expectedFrameCount,
                    extraFrameCount = expectedFrameCount?.let { 0L },
                    targetDurationUs = targetDurationUs,
                    actualDurationUs = actualDurationUs,
                    durationDeltaUs = durationDeltaUs,
                )
            }
            val seen = HashSet<Long>()
            var duplicates = 0
            var nonMonotonic = 0
            for (index in ptsUs.indices) {
                if (!seen.add(ptsUs[index])) duplicates++
                if (index > 0 && ptsUs[index] < ptsUs[index - 1]) nonMonotonic++
            }
            val first = ptsUs.first()
            val last = ptsUs.last()
            val span = if (ptsUs.size >= 2) last - first else 0L
            val intervals = if (ptsUs.size >= 2) {
                ptsUs.zipWithNext { previous, next -> next - previous }
            } else {
                emptyList()
            }
            val averageFps = if (span > 0 && ptsUs.size >= 2) {
                (ptsUs.size - 1) * 1_000_000.0 / span
            } else {
                null
            }
            val actualFrameCount = ptsUs.size.toLong()
            return PtsStats(
                sampleCount = ptsUs.size,
                firstPtsUs = first,
                lastPtsUs = last,
                spanUs = span,
                averageFps = averageFps,
                minIntervalUs = intervals.minOrNull(),
                maxIntervalUs = intervals.maxOrNull(),
                meanIntervalUs = intervals.takeIf { it.isNotEmpty() }?.average(),
                intervalDistributionUs = intervals.groupingBy { it }.eachCount().toSortedMap(),
                duplicateTimestampCount = duplicates,
                nonMonotonicCount = nonMonotonic,
                strictlyIncreasing = duplicates == 0 && nonMonotonic == 0,
                expectedFrameCount = expectedFrameCount,
                actualFrameCount = actualFrameCount,
                missingFrameCount = expectedFrameCount?.let { (it - actualFrameCount).coerceAtLeast(0) },
                extraFrameCount = expectedFrameCount?.let { (actualFrameCount - it).coerceAtLeast(0) },
                targetDurationUs = targetDurationUs,
                actualDurationUs = actualDurationUs,
                durationDeltaUs = durationDeltaUs,
            )
        }
    }

    internal companion object {
        const val SAMPLE_BUFFER_BYTES = 4 * 1024 * 1024

        /** 容器全 sample 扫描期间向卡死检测器报告活跃的采样间隔。 */
        const val ACTIVITY_REPORT_SAMPLES = 1_024

        fun normalizeVideoRotation(degrees: Int): Int = ((degrees % 360) + 360) % 360

        fun videoDisplayWidth(widthPx: Int?, heightPx: Int?, rotationDegrees: Int): Int? {
            if (widthPx == null || heightPx == null) return null
            return if (normalizeVideoRotation(rotationDegrees) % 180 == 0) widthPx else heightPx
        }

        fun videoDisplayHeight(widthPx: Int?, heightPx: Int?, rotationDegrees: Int): Int? {
            if (widthPx == null || heightPx == null) return null
            return if (normalizeVideoRotation(rotationDegrees) % 180 == 0) heightPx else widthPx
        }
    }
}

/**
 * Issue #12：解码通过判定不得仅凭退出码。
 * `-v error` 下错误级日志仅在有解码错误时出现；干净解码日志应为空。
 * 因此：成功且未取消且退出码为 0 且无错误日志，才算通过。
 */
internal object ExportDecodeEvaluator {
    fun passed(succeeded: Boolean, cancelled: Boolean, errorLogs: List<String>): Boolean =
        succeeded && !cancelled && errorLogs.isEmpty()
}
