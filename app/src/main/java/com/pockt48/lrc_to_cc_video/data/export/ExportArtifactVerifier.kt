package com.pockt48.lrc_to_cc_video.data.export

import android.media.MediaExtractor
import android.media.MediaFormat
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 生产发布前产物验证（B-04），复用 B-02.5 Bootstrap 已验证的机制，但落地到正式导出链路：
 *
 * 1. [MediaExtractor] 容器/轨道/MIME/宽高/全 sample 扫描/时长/音轨一致性检查；
 * 2. 设备端 FFmpeg 完整解码 `-v error -xerror -i <file> -f null -`（非 `-c copy` 流复制）；
 * 3. 任何容器/解码失败都 Fail Closed，只有全部通过才允许 [GalleryPublisher.publish]。
 *
 * Issue #12：完整解码不得仅凭退出码放行。通过 `-xerror` 让解码错误以非零退出码暴露，
 * 并同时检查 `-v error` 下捕获到的错误级日志（干净解码应为空），双保险避免可恢复解码错误被误放行。
 */
internal class ExportArtifactVerifier(
    private val ffmpeg: FfmpegEngine,
) {
    data class Result(
        val containerPassed: Boolean,
        val decodePassed: Boolean,
        val failures: List<String>,
        val returnCode: Int?,
        val decodeErrorLogs: List<String>,
    ) {
        val passed: Boolean get() = containerPassed && decodePassed
    }

    suspend fun verify(file: File, plan: ExportPlan, spec: OutputSpec): Result {
        val container = inspectContainer(file, plan, spec)
        val decode = decodeFully(file)
        val failures = container.failures + if (decode.passed) emptyList() else listOf(decode.failure)
        return Result(
            containerPassed = container.passed,
            decodePassed = decode.passed,
            failures = failures,
            returnCode = decode.returnCode,
            decodeErrorLogs = decode.errorLogs,
        )
    }

    suspend fun inspectContainer(file: File, plan: ExportPlan, spec: OutputSpec): ContainerResult =
        withContext(Dispatchers.IO) {
            val expectedAudio = expectedAudio(plan)
            if (!file.isFile || file.length() <= 0L) {
                return@withContext ContainerResult(passed = false, failures = listOf("file-missing-or-empty"))
            }
            val extractor = MediaExtractor()
            try {
                try {
                    extractor.setDataSource(file.absolutePath)
                } catch (error: Exception) {
                    return@withContext ContainerResult(passed = false, failures = listOf("container-open-failed"))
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
                if (videoTracks.isNotEmpty()) {
                    val format = extractor.getTrackFormat(videoTracks.first())
                    val mime = format.getString(MediaFormat.KEY_MIME)
                    val width = format.optionalInt(MediaFormat.KEY_WIDTH)
                    val height = format.optionalInt(MediaFormat.KEY_HEIGHT)
                    val durationUs = format.optionalLong(MediaFormat.KEY_DURATION)
                    if (mime != MediaFormat.MIMETYPE_VIDEO_AVC) failures += "video-mime-mismatch:$mime"
                    if (width != spec.width) failures += "video-width-mismatch:${width ?: "missing"}:expected=${spec.width}"
                    if (height != spec.height) failures += "video-height-mismatch:${height ?: "missing"}:expected=${spec.height}"
                    val expectedDurationUs = plan.clip.durationUs
                    if (durationUs == null || durationUs <= 0L) {
                        failures += "video-duration-missing"
                    } else if (expectedDurationUs > 0L && durationUs < expectedDurationUs / 2) {
                        failures += "video-duration-too-short:$durationUs:expected=$expectedDurationUs"
                    }
                    try {
                        val scan = scanTrack(extractor, videoTracks.first())
                        if (scan.sampleCount == 0) failures += "video-samples-empty"
                        ptsStats = PtsInspector.inspect(scan.ptsUs)
                        if (ptsStats.duplicateTimestampCount > 0) failures += "pts-duplicate-timestamps"
                        if (ptsStats.nonMonotonicCount > 0) failures += "pts-non-monotonic"
                    } catch (error: Exception) {
                        failures += "video-sample-read-failed:${error.message.orEmpty()}"
                    }
                }
                if (audioTracks.isNotEmpty()) {
                    try {
                        if (scanTrack(extractor, audioTracks.first()).sampleCount == 0) failures += "audio-samples-empty"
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
                ContainerResult(passed = failures.isEmpty(), failures = failures)
            } catch (error: Exception) {
                ContainerResult(passed = false, failures = listOf("container-inspection-failed:${error.message.orEmpty()}"))
            } finally {
                extractor.release()
            }
        }

    private suspend fun decodeFully(file: File): DecodeResult {
        // Issue #12：加入 -xerror，让解码错误以非零退出码暴露；同时检查 -v error 下捕获的错误级日志。
        val command = listOf("-v", "error", "-xerror", "-i", file.absolutePath, "-f", "null", "-")
        return try {
            val outcome = ffmpeg.execute(command)
            DecodeResult(
                succeeded = outcome.succeeded,
                cancelled = outcome.cancelled,
                returnCode = outcome.returnCodeValue,
                elapsedMs = outcome.elapsedMs,
                errorLogs = outcome.tailLogs.filter { it.isNotBlank() },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            DecodeResult(
                succeeded = false,
                cancelled = false,
                returnCode = null,
                elapsedMs = 0L,
                errorLogs = listOf("decode-execution-error:${error.message.orEmpty()}"),
            )
        }
    }

    private data class TrackScan(val sampleCount: Int, val keyFrameCount: Int, val ptsUs: List<Long>)

    private fun scanTrack(extractor: MediaExtractor, trackIndex: Int): TrackScan {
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
    )

    data class DecodeResult(
        val succeeded: Boolean,
        val cancelled: Boolean,
        val returnCode: Int?,
        val elapsedMs: Long,
        val errorLogs: List<String>,
    ) {
        val passed: Boolean get() = ExportDecodeEvaluator.passed(succeeded, cancelled, errorLogs)
        val failure: String get() = when {
            cancelled -> "ffmpeg-decode-cancelled"
            errorLogs.isNotEmpty() -> "ffmpeg-decode-errors:${errorLogs.takeLast(3).joinToString(" | ")}"
            else -> "ffmpeg-decode-failed:return-code=$returnCode"
        }
    }

    data class PtsStats(
        val sampleCount: Int,
        val duplicateTimestampCount: Int,
        val nonMonotonicCount: Int,
    )

    object PtsInspector {
        fun inspect(ptsUs: List<Long>): PtsStats {
            val seen = HashSet<Long>()
            var duplicates = 0
            var nonMonotonic = 0
            for (index in ptsUs.indices) {
                if (!seen.add(ptsUs[index])) duplicates++
                if (index > 0 && ptsUs[index] < ptsUs[index - 1]) nonMonotonic++
            }
            return PtsStats(
                sampleCount = ptsUs.size,
                duplicateTimestampCount = duplicates,
                nonMonotonicCount = nonMonotonic,
            )
        }
    }

    private companion object {
        const val SAMPLE_BUFFER_BYTES = 4 * 1024 * 1024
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
