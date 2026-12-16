package com.pockt48.lrc_to_cc_video.debug.bootstrap

import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal data class BootstrapArtifactVerification(
    val artifact: BootstrapArtifactCheck,
    val ffmpegEnvironment: BootstrapFfmpegEnvironment,
    val decode: BootstrapDecodeCheck,
)

/**
 * Bootstrap 产物验证（仅 debug 源集，独立于 B-04 生产发布前验证）：
 *
 * 1. MediaExtractor 容器/轨道/全 sample 扫描：MIME、宽高、实际帧率事实、PTS 单调性、重复时间戳、
 *    帧间隔统计（不定义 CFR/VFR 容差阈值，保持 PENDING）与音轨一致性；
 * 2. 设备端 FFmpeg 完整解码 `-v error -i <file> -f null -`（不是 `-c copy` 流复制），
 *    记录执行环境、版本、退出码与错误日志；
 * 3. 支持超时与取消，超时/取消均 Fail Closed。
 */
internal class BootstrapArtifactVerifier(
    private val ffmpeg: FfmpegEngine,
) {
    suspend fun verify(
        file: File,
        plan: ExportPlan,
        spec: OutputSpec,
        decodeTimeoutMs: Long,
        onDecodeStarted: suspend (List<String>) -> Unit = {},
    ): BootstrapArtifactVerification {
        val artifact = inspectContainer(file, plan, spec)
        val environment = readFfmpegEnvironment()
        val decode = decodeFully(file, decodeTimeoutMs, onDecodeStarted)
        return BootstrapArtifactVerification(artifact, environment, decode)
    }

    suspend fun inspectContainer(
        file: File,
        plan: ExportPlan,
        spec: OutputSpec,
    ): BootstrapArtifactCheck = withContext(Dispatchers.IO) {
        val expectedAudio = expectedBootstrapAudio(plan)
        val fileBytes = if (file.exists()) file.length() else 0L
        if (!file.isFile || fileBytes <= 0L) {
            return@withContext BootstrapArtifactCheck(
                passed = false,
                containerPassed = false,
                ptsPassed = false,
                audioMatchesPlan = false,
                fileBytes = fileBytes,
                containerOpened = false,
                trackCount = 0,
                videoTrackCount = 0,
                audioTrackCount = 0,
                videoMime = null,
                videoWidthPx = null,
                videoHeightPx = null,
                videoFormatFrameRate = null,
                videoDurationUs = null,
                videoSampleCount = 0,
                videoKeyFrameCount = 0,
                videoPts = null,
                audioMime = null,
                audioSampleCount = 0,
                audioDurationUs = null,
                expectedAudio = expectedAudio,
                failures = listOf("file-missing-or-empty"),
                error = null,
            )
        }
        val extractor = MediaExtractor()
        try {
            try {
                extractor.setDataSource(file.absolutePath)
            } catch (error: Exception) {
                return@withContext BootstrapArtifactCheck(
                    passed = false,
                    containerPassed = false,
                    ptsPassed = false,
                    audioMatchesPlan = false,
                    fileBytes = fileBytes,
                    containerOpened = false,
                    trackCount = 0,
                    videoTrackCount = 0,
                    audioTrackCount = 0,
                    videoMime = null,
                    videoWidthPx = null,
                    videoHeightPx = null,
                    videoFormatFrameRate = null,
                    videoDurationUs = null,
                    videoSampleCount = 0,
                    videoKeyFrameCount = 0,
                    videoPts = null,
                    audioMime = null,
                    audioSampleCount = 0,
                    audioDurationUs = null,
                    expectedAudio = expectedAudio,
                    failures = listOf("container-open-failed"),
                    error = error.message ?: error.javaClass.simpleName,
                )
            }
            val containerFailures = mutableListOf<String>()
            val ptsFailures = mutableListOf<String>()
            val audioFailures = mutableListOf<String>()
            val videoTracks = mutableListOf<Int>()
            val audioTracks = mutableListOf<Int>()
            val trackCount = extractor.trackCount
            for (index in 0 until trackCount) {
                val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/") -> videoTracks += index
                    mime.startsWith("audio/") -> audioTracks += index
                }
            }
            if (videoTracks.size != 1) {
                containerFailures += "video-track-count:${videoTracks.size}"
            }
            var videoMime: String? = null
            var videoWidth: Int? = null
            var videoHeight: Int? = null
            var formatFrameRate: Int? = null
            var videoDurationUs: Long? = null
            var videoSampleCount = 0
            var videoKeyFrameCount = 0
            var ptsStats: BootstrapPtsStats? = null
            if (videoTracks.isNotEmpty()) {
                val format = extractor.getTrackFormat(videoTracks.first())
                videoMime = format.getString(MediaFormat.KEY_MIME)
                videoWidth = format.optionalInt(MediaFormat.KEY_WIDTH)
                videoHeight = format.optionalInt(MediaFormat.KEY_HEIGHT)
                formatFrameRate = (format.optionalInt(MediaFormat.KEY_FRAME_RATE) ?: 0).takeIf { it > 0 }
                videoDurationUs = format.optionalLong(MediaFormat.KEY_DURATION)?.takeIf { it > 0 }
                if (videoMime != MediaFormat.MIMETYPE_VIDEO_AVC) {
                    containerFailures += "video-mime-mismatch:$videoMime"
                }
                if (videoWidth != spec.width) {
                    containerFailures += "video-width-mismatch:${videoWidth ?: "missing"}:expected=${spec.width}"
                }
                if (videoHeight != spec.height) {
                    containerFailures += "video-height-mismatch:${videoHeight ?: "missing"}:expected=${spec.height}"
                }
                try {
                    val scan = scanTrack(extractor, videoTracks.first())
                    videoSampleCount = scan.sampleCount
                    videoKeyFrameCount = scan.keyFrameCount
                    ptsStats = BootstrapPtsInspector.inspect(scan.ptsUs)
                    if (videoSampleCount == 0) containerFailures += "video-samples-empty"
                    if (ptsStats.sampleCount > 0 && !ptsStats.strictlyIncreasing) {
                        if (ptsStats.duplicateTimestampCount > 0) {
                            ptsFailures += "pts-duplicate-timestamps:${ptsStats.duplicateTimestampCount}"
                        }
                        if (ptsStats.nonMonotonicCount > 0) {
                            ptsFailures += "pts-non-monotonic:${ptsStats.nonMonotonicCount}"
                        }
                    }
                } catch (error: Exception) {
                    containerFailures += "video-sample-read-failed:${error.message.orEmpty()}"
                }
            }
            var audioMime: String? = null
            var audioSampleCount = 0
            var audioDurationUs: Long? = null
            if (audioTracks.isNotEmpty()) {
                val format = extractor.getTrackFormat(audioTracks.first())
                audioMime = format.getString(MediaFormat.KEY_MIME)
                audioDurationUs = format.optionalLong(MediaFormat.KEY_DURATION)?.takeIf { it > 0 }
                try {
                    val scan = scanTrack(extractor, audioTracks.first())
                    audioSampleCount = scan.sampleCount
                } catch (error: Exception) {
                    audioFailures += "audio-sample-read-failed:${error.message.orEmpty()}"
                }
            }
            when (expectedAudio) {
                BootstrapExpectedAudio.NONE -> {
                    if (audioTracks.isNotEmpty()) {
                        audioFailures += "audio-track-count-mismatch:expected=0:actual=${audioTracks.size}"
                    }
                }
                BootstrapExpectedAudio.AAC -> {
                    if (audioTracks.size != 1) {
                        audioFailures += "audio-track-count-mismatch:expected=1:actual=${audioTracks.size}"
                    } else {
                        if (audioMime != MediaFormat.MIMETYPE_AUDIO_AAC) {
                            audioFailures += "audio-mime-mismatch:expected=${MediaFormat.MIMETYPE_AUDIO_AAC}:actual=$audioMime"
                        }
                        if (audioSampleCount == 0) audioFailures += "audio-samples-empty"
                    }
                }
            }
            val failures = containerFailures + ptsFailures + audioFailures
            val containerPassed = containerFailures.isEmpty()
            val ptsPassed = ptsFailures.isEmpty()
            val audioMatchesPlan = audioFailures.isEmpty()
            BootstrapArtifactCheck(
                passed = failures.isEmpty(),
                containerPassed = containerPassed,
                ptsPassed = ptsPassed,
                audioMatchesPlan = audioMatchesPlan,
                fileBytes = fileBytes,
                containerOpened = true,
                trackCount = trackCount,
                videoTrackCount = videoTracks.size,
                audioTrackCount = audioTracks.size,
                videoMime = videoMime,
                videoWidthPx = videoWidth,
                videoHeightPx = videoHeight,
                videoFormatFrameRate = formatFrameRate,
                videoDurationUs = videoDurationUs,
                videoSampleCount = videoSampleCount,
                videoKeyFrameCount = videoKeyFrameCount,
                videoPts = ptsStats,
                audioMime = audioMime,
                audioSampleCount = audioSampleCount,
                audioDurationUs = audioDurationUs,
                expectedAudio = expectedAudio,
                failures = failures,
                error = null,
            )
        } catch (error: Exception) {
            BootstrapArtifactCheck(
                passed = false,
                containerPassed = false,
                ptsPassed = false,
                audioMatchesPlan = false,
                fileBytes = fileBytes,
                containerOpened = false,
                trackCount = 0,
                videoTrackCount = 0,
                audioTrackCount = 0,
                videoMime = null,
                videoWidthPx = null,
                videoHeightPx = null,
                videoFormatFrameRate = null,
                videoDurationUs = null,
                videoSampleCount = 0,
                videoKeyFrameCount = 0,
                videoPts = null,
                audioMime = null,
                audioSampleCount = 0,
                audioDurationUs = null,
                expectedAudio = expectedAudio,
                failures = listOf("container-inspection-failed"),
                error = "${error.javaClass.simpleName}: ${error.message.orEmpty()}",
            )
        } finally {
            extractor.release()
        }
    }

    private data class TrackScan(
        val sampleCount: Int,
        val keyFrameCount: Int,
        val ptsUs: List<Long>,
    )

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

    private suspend fun readFfmpegEnvironment(): BootstrapFfmpegEnvironment {
        val command = listOf("-version")
        val started = System.nanoTime()
        return try {
            val outcome = withTimeout(VERSION_TIMEOUT_MS) { ffmpeg.execute(command) }
            BootstrapFfmpegEnvironment(
                executionHost = "on-device Android ${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString(",")})",
                dependency = "io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4",
                abis = Build.SUPPORTED_ABIS.toList(),
                versionCommand = command,
                versionSucceeded = outcome.succeeded,
                versionReturnCode = outcome.returnCodeValue,
                versionElapsedMs = outcome.elapsedMs,
                versionLines = outcome.tailLogs.filter { it.isNotBlank() }.take(VERSION_LINE_LIMIT),
            )
        } catch (timeout: TimeoutCancellationException) {
            BootstrapFfmpegEnvironment(
                executionHost = "on-device Android ${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString(",")})",
                dependency = "io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4",
                abis = Build.SUPPORTED_ABIS.toList(),
                versionCommand = command,
                versionSucceeded = false,
                versionReturnCode = -1,
                versionElapsedMs = (System.nanoTime() - started) / 1_000_000,
                versionLines = listOf("version-query-timeout:${VERSION_TIMEOUT_MS}ms"),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            BootstrapFfmpegEnvironment(
                executionHost = "on-device Android ${Build.VERSION.SDK_INT} (${Build.SUPPORTED_ABIS.joinToString(",")})",
                dependency = "io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4",
                abis = Build.SUPPORTED_ABIS.toList(),
                versionCommand = command,
                versionSucceeded = false,
                versionReturnCode = -1,
                versionElapsedMs = (System.nanoTime() - started) / 1_000_000,
                versionLines = listOf("version-query-error:${error.message.orEmpty()}"),
            )
        }
    }

    private suspend fun decodeFully(
        file: File,
        timeoutMs: Long,
        onDecodeStarted: suspend (List<String>) -> Unit,
    ): BootstrapDecodeCheck {
        // Issue #12：加入 -xerror 并配合 BootstrapDecodeCheck.passed 的错误日志检查，避免可恢复解码错误被放行。
        val command = listOf("-v", "error", "-xerror", "-i", file.absolutePath, "-f", "null", "-")
        onDecodeStarted(command)
        val cancellation = AtomicReference<FfmpegEngine.CancellationReport?>(null)
        val started = System.nanoTime()
        return try {
            val outcome = withTimeout(timeoutMs) {
                ffmpeg.execute(command, onCancelled = { report -> cancellation.set(report) })
            }
            BootstrapDecodeCheck(
                command = command,
                decodeMode = "full-decode-to-null",
                streamCopy = false,
                succeeded = outcome.succeeded,
                timedOut = false,
                cancelled = outcome.cancelled,
                returnCode = outcome.returnCodeValue,
                elapsedMs = outcome.elapsedMs,
                reportedVideoFrames = outcome.reportedVideoFrames,
                reportedMediaDurationUs = outcome.reportedMediaDurationUs,
                cancellationTerminated = null,
                cancellationLatencyMs = null,
                tailLogs = outcome.tailLogs,
                error = if (outcome.succeeded) null else "ffmpeg exited with code ${outcome.returnCodeValue}",
            )
        } catch (timeout: TimeoutCancellationException) {
            val report = cancellation.get()
            BootstrapDecodeCheck(
                command = command,
                decodeMode = "full-decode-to-null",
                streamCopy = false,
                succeeded = false,
                timedOut = true,
                cancelled = false,
                returnCode = report?.returnCodeValue,
                elapsedMs = (System.nanoTime() - started) / 1_000_000,
                reportedVideoFrames = 0,
                reportedMediaDurationUs = 0L,
                cancellationTerminated = report?.terminated,
                cancellationLatencyMs = report?.terminationLatencyMs,
                tailLogs = emptyList(),
                error = "decode-timeout:${timeoutMs}ms",
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            BootstrapDecodeCheck(
                command = command,
                decodeMode = "full-decode-to-null",
                streamCopy = false,
                succeeded = false,
                timedOut = false,
                cancelled = false,
                returnCode = null,
                elapsedMs = (System.nanoTime() - started) / 1_000_000,
                reportedVideoFrames = 0,
                reportedMediaDurationUs = 0L,
                cancellationTerminated = null,
                cancellationLatencyMs = null,
                tailLogs = emptyList(),
                error = "${error.javaClass.simpleName}: ${error.message.orEmpty()}",
            )
        }
    }

    private fun MediaFormat.optionalInt(key: String): Int? =
        if (containsKey(key)) getInteger(key) else null

    private fun MediaFormat.optionalLong(key: String): Long? =
        if (containsKey(key)) getLong(key) else null

    private companion object {
        const val SAMPLE_BUFFER_BYTES = 4 * 1024 * 1024
        const val VERSION_TIMEOUT_MS = 10_000L
        const val VERSION_LINE_LIMIT = 12
    }
}
