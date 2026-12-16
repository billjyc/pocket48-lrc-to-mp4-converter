package com.pockt48.lrc_to_cc_video.debug.bootstrap

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import org.json.JSONArray
import org.json.JSONObject

/**
 * UX-03-03-B-02.5 独立 Bootstrap 验证模型（仅 debug 源集，不进入 release）。
 *
 * 本文件只包含纯数据与判定规则，不依赖 Android/Media3，可在 JVM 单测中直接验证。
 * 严格区分：请求编码器（requested）、实际捕获编码器（actual）与人工审核后的 VERIFIED。
 * Bootstrap 永远不生成或提升 VERIFIED，只产出等待人工审核的候选记录。
 */
internal enum class BootstrapStatus {
    /** 所有检查通过、身份被确认，仅作为候选记录等待人工审核。 */
    PENDING_HUMAN_REVIEW,

    /** 已执行检查但存在不合格项（身份不一致、产物/解码/清理失败等）。 */
    NOT_ELIGIBLE,

    /** 编码或验证被取消。 */
    CANCELLED,

    /** 编码或完整解码超时。 */
    TIMEOUT,

    /** 候选选择、环境采集或编码执行失败。 */
    FAILED,

    /** 声明能力查询明确返回目标规格不支持。 */
    UNSUPPORTED,
}

internal data class BootstrapBuildInfo(
    val gitHeadSha: String,
    val workingTreeDirty: Boolean?,
    val apkSha256: String?,
    val versionName: String?,
    val versionCode: Int?,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("gitHeadSha", gitHeadSha)
        putNullable("workingTreeDirty", workingTreeDirty)
        putNullable("apkSha256", apkSha256)
        putNullable("versionName", versionName)
        putNullable("versionCode", versionCode)
    }
}

internal data class BootstrapFixtureSummary(
    val fixtureId: String,
    val clipDurationUs: Long,
    val expectedFrameCount: Long,
    val sourceFile: String?,
    val sourceSha256: String?,
    val sourceBytes: Long?,
    val timelineComments: Int,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("fixtureId", fixtureId)
        put("clipDurationUs", clipDurationUs)
        put("expectedFrameCount", expectedFrameCount)
        putNullable("sourceFile", sourceFile)
        putNullable("sourceSha256", sourceSha256)
        putNullable("sourceBytes", sourceBytes)
        put("timelineComments", timelineComments)
    }
}

internal data class BootstrapEncoderCapture(
    val taskId: String,
    val requestedCodecName: String,
    val capturedVideoCodecName: String?,
    val capturedAudioCodecName: String?,
    val captureSource: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("taskId", taskId)
        put("requestedCodecName", requestedCodecName)
        putNullable("capturedVideoCodecName", capturedVideoCodecName)
        putNullable("capturedAudioCodecName", capturedAudioCodecName)
        put("captureSource", captureSource)
    }
}

internal data class BootstrapEncodeSummary(
    val elapsedMs: Long,
    val outputBytes: Long,
    val outputSha256: String?,
    val archivedArtifactName: String?,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("elapsedMs", elapsedMs)
        put("outputBytes", outputBytes)
        putNullable("outputSha256", outputSha256)
        putNullable("archivedArtifactName", archivedArtifactName)
    }
}

internal data class BootstrapPtsStats(
    val sampleCount: Int,
    val firstPtsUs: Long?,
    val lastPtsUs: Long?,
    val spanUs: Long,
    val averageFps: Double?,
    val minIntervalUs: Long?,
    val maxIntervalUs: Long?,
    val meanIntervalUs: Double?,
    val duplicateTimestampCount: Int,
    val nonMonotonicCount: Int,
    val strictlyIncreasing: Boolean,
    /** CFR/VFR 产品语义与容差阈值按既有契约保持 PENDING，本阶段不定义通过阈值。 */
    val frameRateTolerancePolicy: String = "PENDING",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("sampleCount", sampleCount)
        putNullable("firstPtsUs", firstPtsUs)
        putNullable("lastPtsUs", lastPtsUs)
        put("spanUs", spanUs)
        putNullable("averageFps", averageFps)
        putNullable("minIntervalUs", minIntervalUs)
        putNullable("maxIntervalUs", maxIntervalUs)
        putNullable("meanIntervalUs", meanIntervalUs)
        put("duplicateTimestampCount", duplicateTimestampCount)
        put("nonMonotonicCount", nonMonotonicCount)
        put("strictlyIncreasing", strictlyIncreasing)
        put("frameRateTolerancePolicy", frameRateTolerancePolicy)
    }
}

internal object BootstrapPtsInspector {
    fun inspect(ptsUs: List<Long>): BootstrapPtsStats {
        if (ptsUs.isEmpty()) {
            return BootstrapPtsStats(
                sampleCount = 0,
                firstPtsUs = null,
                lastPtsUs = null,
                spanUs = 0,
                averageFps = null,
                minIntervalUs = null,
                maxIntervalUs = null,
                meanIntervalUs = null,
                duplicateTimestampCount = 0,
                nonMonotonicCount = 0,
                strictlyIncreasing = false,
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
        val intervals = if (ptsUs.size >= 2) ptsUs.zipWithNext { previous, next -> next - previous } else emptyList()
        val averageFps = if (span > 0 && ptsUs.size >= 2) {
            (ptsUs.size - 1) * 1_000_000.0 / span
        } else {
            null
        }
        return BootstrapPtsStats(
            sampleCount = ptsUs.size,
            firstPtsUs = first,
            lastPtsUs = last,
            spanUs = span,
            averageFps = averageFps,
            minIntervalUs = intervals.minOrNull(),
            maxIntervalUs = intervals.maxOrNull(),
            meanIntervalUs = intervals.takeIf { it.isNotEmpty() }?.average(),
            duplicateTimestampCount = duplicates,
            nonMonotonicCount = nonMonotonic,
            strictlyIncreasing = duplicates == 0 && nonMonotonic == 0,
        )
    }
}

internal enum class BootstrapExpectedAudio { NONE, AAC }

internal fun expectedBootstrapAudio(plan: ExportPlan): BootstrapExpectedAudio = when (plan.audio) {
    ExportAudioTrack.Original -> BootstrapExpectedAudio.AAC
    ExportAudioTrack.NoTrack, ExportAudioTrack.PureDanmu -> BootstrapExpectedAudio.NONE
}

internal enum class BootstrapEncoderSelectionReason {
    EXPLICIT,
    DETERMINISTIC_DEFAULT,
    REQUESTED_NOT_IN_CANDIDATES,
    NO_CANDIDATE,
}

internal data class BootstrapEncoderSelection(
    val encoder: EncoderIdentity?,
    val reason: BootstrapEncoderSelectionReason,
)

/** 确定性候选选择：显式指定优先；否则硬件编码器优先、同硬件属性按编码器名升序，不依赖系统枚举顺序。 */
internal fun selectBootstrapEncoder(
    candidates: List<EncoderIdentity>,
    requestedCodecName: String?,
): BootstrapEncoderSelection {
    val ordered = candidates.distinct()
        .sortedWith(compareBy<EncoderIdentity> { !it.hardwareAccelerated }.thenBy { it.codecName })
    if (requestedCodecName != null) {
        val explicit = ordered.firstOrNull { it.codecName == requestedCodecName }
        return if (explicit != null) {
            BootstrapEncoderSelection(explicit, BootstrapEncoderSelectionReason.EXPLICIT)
        } else {
            BootstrapEncoderSelection(null, BootstrapEncoderSelectionReason.REQUESTED_NOT_IN_CANDIDATES)
        }
    }
    val first = ordered.firstOrNull()
        ?: return BootstrapEncoderSelection(null, BootstrapEncoderSelectionReason.NO_CANDIDATE)
    return BootstrapEncoderSelection(first, BootstrapEncoderSelectionReason.DETERMINISTIC_DEFAULT)
}

/** 把捕获到的实际编码器名解析为环境/候选中的两字段身份；解析不到即身份无法确认。 */
internal fun resolveBootstrapActualEncoder(
    capturedCodecName: String?,
    candidates: List<EncoderIdentity>,
): EncoderIdentity? {
    if (capturedCodecName == null) return null
    return candidates.firstOrNull { it.codecName == capturedCodecName }
}

internal data class BootstrapEligibilityInput(
    val environmentReady: Boolean,
    val declarationSupported: Boolean,
    val taskId: String,
    val requestedEncoder: EncoderIdentity?,
    val actualEncoder: EncoderIdentity?,
    val capturedVideoCodecName: String?,
    val captureTaskId: String?,
    val encodeSucceeded: Boolean,
    val outputProduced: Boolean,
    val containerPassed: Boolean,
    val ptsPassed: Boolean,
    val audioTrackMatchesPlan: Boolean,
    val ffmpegDecodePassed: Boolean,
    val tempCleanupSucceeded: Boolean,
    val cancelled: Boolean = false,
    val timedOut: Boolean = false,
)

internal data class BootstrapEligibility(
    val eligibleForVerifiedReview: Boolean,
    val reasons: List<String>,
)

internal object BootstrapEligibilityEvaluator {
    fun evaluate(input: BootstrapEligibilityInput): BootstrapEligibility {
        val reasons = mutableListOf<String>()
        if (input.cancelled) reasons += "cancelled"
        if (input.timedOut) reasons += "timed-out"
        if (!input.environmentReady) reasons += "environment-not-ready"
        if (!input.declarationSupported) reasons += "declaration-not-supported"
        if (input.requestedEncoder == null) reasons += "requested-encoder-missing"
        if (input.capturedVideoCodecName == null) {
            reasons += "actual-encoder-not-captured"
        } else if (input.actualEncoder == null) {
            reasons += "actual-encoder-unresolved"
        }
        if (input.captureTaskId == null || input.captureTaskId != input.taskId) {
            reasons += "encoder-capture-task-id-mismatch"
        }
        if (input.requestedEncoder != null && input.actualEncoder != null &&
            input.requestedEncoder != input.actualEncoder
        ) {
            reasons += "actual-encoder-differs-from-requested"
        }
        if (!input.encodeSucceeded) reasons += "encode-failed"
        if (!input.outputProduced) reasons += "output-missing-or-empty"
        if (!input.containerPassed) reasons += "container-verification-failed"
        if (!input.ptsPassed) reasons += "pts-verification-failed"
        if (!input.audioTrackMatchesPlan) reasons += "audio-track-mismatch"
        if (!input.ffmpegDecodePassed) reasons += "ffmpeg-decode-failed"
        if (!input.tempCleanupSucceeded) reasons += "temp-cleanup-failed"
        return BootstrapEligibility(
            eligibleForVerifiedReview = reasons.isEmpty(),
            reasons = reasons,
        )
    }
}

internal data class BootstrapArtifactCheck(
    val passed: Boolean,
    val containerPassed: Boolean,
    val ptsPassed: Boolean,
    val audioMatchesPlan: Boolean,
    val fileBytes: Long,
    val containerOpened: Boolean,
    val trackCount: Int,
    val videoTrackCount: Int,
    val audioTrackCount: Int,
    val videoMime: String?,
    val videoWidthPx: Int?,
    val videoHeightPx: Int?,
    val videoFormatFrameRate: Int?,
    val videoDurationUs: Long?,
    val videoSampleCount: Int,
    val videoKeyFrameCount: Int,
    val videoPts: BootstrapPtsStats?,
    val audioMime: String?,
    val audioSampleCount: Int,
    val audioDurationUs: Long?,
    val expectedAudio: BootstrapExpectedAudio,
    val failures: List<String>,
    val error: String?,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("passed", passed)
        put("containerPassed", containerPassed)
        put("ptsPassed", ptsPassed)
        put("audioMatchesPlan", audioMatchesPlan)
        put("fileBytes", fileBytes)
        put("containerOpened", containerOpened)
        put("trackCount", trackCount)
        put("videoTrackCount", videoTrackCount)
        put("audioTrackCount", audioTrackCount)
        putNullable("videoMime", videoMime)
        putNullable("videoWidthPx", videoWidthPx)
        putNullable("videoHeightPx", videoHeightPx)
        putNullable("videoFormatFrameRate", videoFormatFrameRate)
        putNullable("videoDurationUs", videoDurationUs)
        put("videoSampleCount", videoSampleCount)
        put("videoKeyFrameCount", videoKeyFrameCount)
        put("videoPts", videoPts?.toJson() ?: JSONObject.NULL)
        putNullable("audioMime", audioMime)
        put("audioSampleCount", audioSampleCount)
        putNullable("audioDurationUs", audioDurationUs)
        put("expectedAudio", expectedAudio.name)
        put("failures", JSONArray(failures))
        putNullable("error", error)
    }
}

internal data class BootstrapFfmpegEnvironment(
    val executionHost: String,
    val dependency: String,
    val abis: List<String>,
    val versionCommand: List<String>,
    val versionSucceeded: Boolean,
    val versionReturnCode: Int,
    val versionElapsedMs: Long,
    val versionLines: List<String>,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("executionHost", executionHost)
        put("dependency", dependency)
        put("abis", JSONArray(abis))
        put("versionCommand", JSONArray(versionCommand))
        put("versionSucceeded", versionSucceeded)
        put("versionReturnCode", versionReturnCode)
        put("versionElapsedMs", versionElapsedMs)
        put("versionLines", JSONArray(versionLines))
    }
}

internal data class BootstrapDecodeCheck(
    val command: List<String>,
    val decodeMode: String,
    val streamCopy: Boolean,
    val succeeded: Boolean,
    val timedOut: Boolean,
    val cancelled: Boolean,
    val returnCode: Int?,
    val elapsedMs: Long,
    val reportedVideoFrames: Int,
    val reportedMediaDurationUs: Long,
    val cancellationTerminated: Boolean?,
    val cancellationLatencyMs: Long?,
    val tailLogs: List<String>,
    val error: String?,
) {
    // Issue #12：不得仅凭退出码放行；`-v error` 下出现错误级日志即判失败。
    val passed: Boolean
        get() = succeeded && !timedOut && !cancelled && returnCode == 0 && tailLogs.none { it.isNotBlank() }

    fun toJson(): JSONObject = JSONObject().apply {
        put("command", JSONArray(command))
        put("decodeMode", decodeMode)
        put("streamCopy", streamCopy)
        put("passed", passed)
        put("succeeded", succeeded)
        put("timedOut", timedOut)
        put("cancelled", cancelled)
        putNullable("returnCode", returnCode)
        put("elapsedMs", elapsedMs)
        put("reportedVideoFrames", reportedVideoFrames)
        put("reportedMediaDurationUs", reportedMediaDurationUs)
        putNullable("cancellationTerminated", cancellationTerminated)
        putNullable("cancellationLatencyMs", cancellationLatencyMs)
        put("tailLogs", JSONArray(tailLogs))
        putNullable("error", error)
    }
}

internal data class BootstrapTempCleanup(
    val tempDirectory: String,
    val deleted: Boolean,
    val leftovers: List<String>,
) {
    val succeeded: Boolean get() = deleted && leftovers.isEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("tempDirectory", tempDirectory)
        put("deleted", deleted)
        put("leftovers", JSONArray(leftovers))
        put("succeeded", succeeded)
    }
}

internal data class BootstrapCandidateRecord(
    val taskId: String,
    val generatedAtUtc: String,
    val status: BootstrapStatus,
    val eligibilityReasons: List<String>,
    val build: BootstrapBuildInfo,
    val device: DeviceIdentity,
    val environmentResolution: String,
    val environmentFingerprint: DeviceEnvironmentFingerprint?,
    val media3Version: String?,
    val pipelineVersion: Int,
    val spec: OutputSpec,
    val mode: ExportMode,
    val fixture: BootstrapFixtureSummary,
    val declarationQuery: String,
    val candidateEncoders: List<EncoderIdentity>,
    val requestedEncoderName: String?,
    val requestedEncoder: EncoderIdentity?,
    val requestedSelectionReason: String?,
    val actualEncoder: EncoderIdentity?,
    val actualCapture: BootstrapEncoderCapture?,
    val failureStage: String?,
    val failures: List<String>,
    val encode: BootstrapEncodeSummary?,
    val artifact: BootstrapArtifactCheck?,
    val decode: BootstrapDecodeCheck?,
    val ffmpegEnvironment: BootstrapFfmpegEnvironment?,
    val tempCleanup: BootstrapTempCleanup,
    val notes: List<String>,
) {
    val eligibleForVerifiedReview: Boolean
        get() = status == BootstrapStatus.PENDING_HUMAN_REVIEW && eligibilityReasons.isEmpty()

    fun toJson(): JSONObject = JSONObject().apply {
        put("schemaVersion", 1)
        put("kind", "muke-bootstrap-candidate")
        put("taskId", taskId)
        put("generatedAtUtc", generatedAtUtc)
        put("status", status.name)
        put("failureStage", failureStage ?: JSONObject.NULL)
        put("failures", JSONArray(failures))
        put("eligibilityReasons", JSONArray(eligibilityReasons))
        put("verified", false)
        put("humanReview", JSONObject().apply {
            put(
                "status",
                if (eligibleForVerifiedReview) "PENDING_HUMAN_REVIEW" else "NOT_ELIGIBLE",
            )
            put("reviewed", false)
            put("eligibleForVerifiedReview", eligibleForVerifiedReview)
        })
        put("encoderIdentity", JSONObject().apply {
            put("requested", requestedEncoder?.toBootstrapJson() ?: JSONObject.NULL)
            put("requestedNameInput", requestedEncoderName ?: JSONObject.NULL)
            put("requestedSelectionReason", requestedSelectionReason ?: JSONObject.NULL)
            put("actual", actualEncoder?.toBootstrapJson() ?: JSONObject.NULL)
            put("actualCapture", actualCapture?.toJson() ?: JSONObject.NULL)
            put("verified", JSONObject.NULL)
            put("verifiedNote", "Bootstrap 不生成或提升 VERIFIED；须人工审核后随版本内置 Registry。")
        })
        put("build", build.toJson())
        put("device", device.toBootstrapJson())
        put("environmentResolution", environmentResolution)
        put("environmentFingerprint", environmentFingerprint?.toBootstrapJson() ?: JSONObject.NULL)
        putNullable("media3Version", media3Version)
        put("pipelineVersion", pipelineVersion)
        put("outputSpec", spec.toBootstrapJson())
        put("mode", mode.name)
        put("fixture", fixture.toJson())
        put("declarationQuery", declarationQuery)
        put("candidateEncoders", JSONArray(candidateEncoders.map { it.toBootstrapJson() }))
        put("encode", encode?.toJson() ?: JSONObject.NULL)
        put("artifact", artifact?.toJson() ?: JSONObject.NULL)
        put("fullDecode", decode?.toJson() ?: JSONObject.NULL)
        put("ffmpegEnvironment", ffmpegEnvironment?.toJson() ?: JSONObject.NULL)
        put("tempCleanup", tempCleanup.toJson())
        put("notes", JSONArray(notes))
    }
}

internal fun EncoderIdentity.toBootstrapJson(): JSONObject = JSONObject().apply {
    put("codecName", codecName)
    put("hardwareAccelerated", hardwareAccelerated)
}

internal fun OutputSpec.toBootstrapJson(): JSONObject = JSONObject().apply {
    put("width", width)
    put("height", height)
    put("fps", fps)
}

internal fun DeviceIdentity.toBootstrapJson(): JSONObject = JSONObject().apply {
    put("manufacturer", manufacturer)
    put("model", model)
    put("androidApi", androidApi)
}

internal fun DeviceEnvironmentFingerprint.toBootstrapJson(): JSONObject = JSONObject().apply {
    putNullable("buildFingerprint", buildFingerprint)
    put("avcEncoders", JSONArray(avcEncoders.map { it.toBootstrapJson() }))
    putNullable("media3Version", media3Version)
    put("pipelineVersion", pipelineVersion)
}

private fun JSONObject.putNullable(key: String, value: Any?) {
    put(key, value ?: JSONObject.NULL)
}
