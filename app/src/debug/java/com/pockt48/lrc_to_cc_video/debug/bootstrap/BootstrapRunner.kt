package com.pockt48.lrc_to_cc_video.debug.bootstrap

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import com.pockt48.lrc_to_cc_video.data.export.engine.CompositionPipelineVersion
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

internal data class BootstrapRunRequest(
    val taskId: String,
    val spec: OutputSpec,
    val mode: ExportMode,
    val requestedEncoderName: String? = null,
    val compositionFixtureFile: File? = null,
    val clipDurationUs: Long = BootstrapTestSamples.DEFAULT_CLIP_DURATION_US,
    val encodeTimeoutMs: Long = 120_000L,
    val decodeTimeoutMs: Long = 120_000L,
    val buildInfo: BootstrapBuildInfo = BootstrapBuildInfo(
        gitHeadSha = "UNKNOWN",
        workingTreeDirty = null,
        apkSha256 = null,
        versionName = null,
        versionCode = null,
    ),
)

/**
 * 独立 Bootstrap 验证执行器（仅 debug 源集）：
 *
 * 1. 采集环境与设备身份，查询指定规格的 AVC 候选编码器（复用生产声明能力查询）；
 * 2. 独立测试机制确定性选择并请求目标编码器（不依赖 VERIFIED 记录，不依赖 B-04）；
 * 3. 使用 Bootstrap Media3 管线（真实渲染/合成原语 + 独立捕获工厂）生成测试 MP4；
 * 4. 将捕获的实际编码器绑定唯一任务 ID，执行容器/PTS/音轨/FFmpeg 完整解码验证；
 * 5. 归档候选记录与产物，状态最多为 `PENDING_HUMAN_REVIEW`，永不生成或提升 VERIFIED。
 */
@OptIn(markerClass = [UnstableApi::class])
internal class BootstrapRunner(
    private val context: Context,
    private val environmentCollector: DeviceEnvironmentCollector,
    private val declarationQuery: DeclarationCapabilityQuery,
    private val ffmpeg: FfmpegEngine,
    private val evidenceRoot: File = File(
        context.getExternalFilesDir(null) ?: context.filesDir,
        "bootstrap-evidence",
    ),
    private val fileOps: BootstrapFileOps = BootstrapFileOps(),
) {
    fun evidenceDirectory(taskId: String): File = File(evidenceRoot, taskId)

    suspend fun run(
        request: BootstrapRunRequest,
        hooks: BootstrapRunHooks = BootstrapRunHooks(),
    ): BootstrapCandidateRecord {
        val evidenceDir = evidenceDirectory(request.taskId)
        val workDir = File(File(context.cacheDir, "bootstrap-temp"), request.taskId)
        val generatedAtUtc = Instant.now().toString()
        val state = BootstrapRunState(
            request = request,
            evidenceDir = evidenceDir,
            workDir = workDir,
            generatedAtUtc = generatedAtUtc,
            collection = DeviceEnvironmentCollection(
                DeviceIdentity(
                    manufacturer = Build.MANUFACTURER.orEmpty(),
                    model = Build.MODEL.orEmpty(),
                    androidApi = Build.VERSION.SDK_INT,
                ),
                EnvironmentResolution.Incomplete,
            ),
            fixture = bootstrapFixtureSummary(request, sha256 = null, bytes = null),
        )
        var stage = "prepare-evidence"
        try {
            withContext(Dispatchers.IO) { fileOps.ensureDirectory(evidenceDir) }
            stage = "prepare-work"
            withContext(Dispatchers.IO) { fileOps.resetDirectory(workDir) }
            stage = "prepare-fixture"
            val fixtureSha = withContext(Dispatchers.IO) {
                request.compositionFixtureFile?.takeIf { it.isFile }?.let { fileOps.hashFile(it) }
            }
            val fixtureBytes = withContext(Dispatchers.IO) {
                request.compositionFixtureFile?.takeIf { it.isFile }?.let { fileOps.fileLength(it) }
            }
            state.fixture = bootstrapFixtureSummary(request, fixtureSha, fixtureBytes)
            stage = "prepare-environment"
            state.collection = environmentCollector.collect()
            stage = "run"
            runWithState(state, hooks)
            stage = "archive"
            return writeRecord(state)
        } catch (cancelled: CancellationException) {
            state.status = BootstrapStatus.CANCELLED
            state.failureStage = if (stage == "run") state.failureStage ?: "encode" else stage
            if ("cancelled" !in state.failures) state.failures += "cancelled"
            state.tempCleanup = cleanupTemp(workDir)
            withContext(NonCancellable) {
                runCatching { writeRecord(state) }.onFailure { archiveError ->
                    if (stage != "archive") {
                        state.failures += "archive-record-error:${archiveError.describe()}"
                    }
                }
            }
            throw cancelled
        } catch (error: Exception) {
            state.status = BootstrapStatus.FAILED
            state.failureStage = if (stage == "run") state.failureStage ?: stage else stage
            state.failures += "$stage-error:${error.describe()}"
            state.tempCleanup = cleanupTemp(workDir)
            if (stage != "archive") {
                withContext(NonCancellable) {
                    runCatching { writeRecord(state) }.onFailure { archiveError ->
                        state.failures += "archive-record-error:${archiveError.describe()}"
                    }
                }
            }
            return state.toRecord(state.eligibility())
        }
    }

    private fun bootstrapFixtureSummary(
        request: BootstrapRunRequest,
        sha256: String?,
        bytes: Long?,
    ): BootstrapFixtureSummary = BootstrapFixtureSummary(
        fixtureId = BootstrapTestSamples.fixtureId(request.mode),
        clipDurationUs = request.clipDurationUs,
        expectedFrameCount = BootstrapTestSamples.expectedFrameCount(request.clipDurationUs),
        sourceFile = request.compositionFixtureFile?.name?.takeIf { request.mode == ExportMode.Composition },
        sourceSha256 = sha256?.takeIf { request.mode == ExportMode.Composition },
        sourceBytes = bytes?.takeIf { request.mode == ExportMode.Composition },
        timelineComments = BootstrapTestSamples.TIMELINE.size,
    )

    private fun Throwable.describe(): String =
        "${javaClass.simpleName}:${message.orEmpty()}"

    private suspend fun runWithState(state: BootstrapRunState, hooks: BootstrapRunHooks) {
        val request = state.request
        val fingerprint = (state.collection.resolution as? EnvironmentResolution.Ready)?.fingerprint
        if (state.collection.resolution !is EnvironmentResolution.Ready) {
            state.status = BootstrapStatus.FAILED
            state.failureStage = "environment"
            state.failures += "environment-not-ready:${resolutionName(state.collection.resolution)}"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        }
        val catalog = BootstrapEncoderCatalog(declarationQuery)
        state.candidateQuery = catalog.query(request.spec)
        val declaration = state.candidateQuery.declaration
        if (declaration !is CapabilityQueryResult.Supported) {
            state.status = if (declaration == CapabilityQueryResult.Unsupported) {
                BootstrapStatus.UNSUPPORTED
            } else {
                BootstrapStatus.FAILED
            }
            state.failureStage = "candidate-query"
            state.failures += "declaration-not-supported:${state.candidateQuery.declarationSummary}"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        }
        state.selection = selectBootstrapEncoder(state.candidateQuery.candidates, request.requestedEncoderName)
        if (state.selection.encoder == null) {
            state.status = BootstrapStatus.FAILED
            state.failureStage = "encoder-selection"
            state.failures += "encoder-selection-failed:${state.selection.reason.name}"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        }
        val requestedEncoder = requireNotNull(state.selection.encoder)
        val fixtureFile = request.compositionFixtureFile
        if (request.mode == ExportMode.Composition && (fixtureFile == null || !fixtureFile.isFile)) {
            state.status = BootstrapStatus.FAILED
            state.failureStage = "fixture"
            state.failures += "composition-fixture-missing"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        }
        val fixtureMetadata = try {
            fixtureFile?.let { withContext(Dispatchers.IO) { BootstrapTestSamples.readMetadata(it) } }
        } catch (error: Exception) {
            state.status = BootstrapStatus.FAILED
            state.failureStage = "fixture"
            state.failures += "fixture-read-error:${error.javaClass.simpleName}:${error.message.orEmpty()}"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        }
        val plan = runCatching {
            BootstrapTestSamples.plan(
                spec = request.spec,
                mode = request.mode,
                clipDurationUs = request.clipDurationUs,
                fixtureFile = fixtureFile,
                fixtureMetadata = fixtureMetadata,
            )
        }.getOrElse { error ->
            state.status = BootstrapStatus.FAILED
            state.failureStage = "fixture"
            state.failures += "fixture-plan-failed:${error.message.orEmpty()}"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        }
        val identityCandidates = bootstrapIdentityCandidates(state.candidateQuery.candidates, fingerprint?.avcEncoders)
        val pipeline = BootstrapMedia3Pipeline(context)
        val outputTemp = File(state.workDir, "output.mp4")
        val pipelineResult = try {
            withTimeout(request.encodeTimeoutMs) {
                pipeline.encode(
                    taskId = request.taskId,
                    requestedCodecName = requestedEncoder.codecName,
                    plan = plan,
                    fixtureFile = fixtureFile,
                    fixtureMetadata = fixtureMetadata,
                    workDir = state.workDir,
                    output = outputTemp,
                    hooks = hooks,
                )
            }
        } catch (timeout: TimeoutCancellationException) {
            state.status = BootstrapStatus.TIMEOUT
            state.failureStage = "encode"
            state.failures += "encode-timeout:${request.encodeTimeoutMs}ms"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            state.status = BootstrapStatus.FAILED
            state.failureStage = "encode"
            state.failures += "encode-error:${error.message.orEmpty()}"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        }

        state.capture = BootstrapEncoderCapture(
            taskId = request.taskId,
            requestedCodecName = requestedEncoder.codecName,
            capturedVideoCodecName = pipelineResult.capturedVideoCodecName,
            capturedAudioCodecName = pipelineResult.capturedAudioCodecName,
            captureSource = pipelineResult.captureSource,
        )
        state.actualEncoder = resolveBootstrapActualEncoder(pipelineResult.capturedVideoCodecName, identityCandidates)

        val artifactFile = File(state.evidenceDir, "artifact.mp4")
        val outputBytes: Long
        val outputSha: String?
        try {
            val archived = withContext(Dispatchers.IO) {
                if (outputTemp.isFile && outputTemp.length() > 0L) {
                    fileOps.copyArtifact(outputTemp, artifactFile)
                    val bytes = fileOps.fileLength(artifactFile)
                    val sha = if (bytes > 0L) fileOps.hashFile(artifactFile) else null
                    bytes to sha
                } else {
                    0L to null
                }
            }
            outputBytes = archived.first
            outputSha = archived.second
        } catch (error: Exception) {
            state.status = BootstrapStatus.FAILED
            state.failureStage = "archive-artifact"
            state.failures += "archive-artifact-error:${error.javaClass.simpleName}:${error.message.orEmpty()}"
            state.tempCleanup = cleanupTemp(state.workDir)
            return
        }
        state.encode = BootstrapEncodeSummary(
            elapsedMs = pipelineResult.elapsedMs,
            outputBytes = outputBytes,
            outputSha256 = outputSha,
            archivedArtifactName = artifactFile.name.takeIf { outputBytes > 0L },
        )
        state.tempCleanup = cleanupTemp(state.workDir)

        val verifier = BootstrapArtifactVerifier(ffmpeg)
        val verification = verifier.verify(
            file = artifactFile,
            plan = plan,
            spec = request.spec,
            decodeTimeoutMs = request.decodeTimeoutMs,
        )
        state.artifact = verification.artifact
        state.decode = verification.decode
        state.ffmpegEnvironment = verification.ffmpegEnvironment
        if (!verification.artifact.passed) {
            state.failures += verification.artifact.failures
            if (verification.artifact.error != null) state.failures += "artifact-error:${verification.artifact.error}"
        }
        if (!verification.decode.passed) {
            verification.decode.error?.let { state.failures += "decode-error:$it" }
        }
        val eligibility = state.eligibility()
        state.status = when {
            verification.decode.timedOut -> BootstrapStatus.TIMEOUT
            eligibility.eligibleForVerifiedReview -> BootstrapStatus.PENDING_HUMAN_REVIEW
            else -> BootstrapStatus.NOT_ELIGIBLE
        }
        if (verification.decode.timedOut) {
            state.failureStage = "decode"
        } else if (state.status != BootstrapStatus.PENDING_HUMAN_REVIEW) {
            state.failureStage = state.failureStage ?: "verification"
            state.failures += eligibility.reasons.filterNot { it in state.failures }
        }
    }

    private suspend fun cleanupTemp(workDir: File): BootstrapTempCleanup =
        withContext(NonCancellable + Dispatchers.IO) {
            fileOps.cleanupTemp(workDir)
        }

    private suspend fun writeRecord(state: BootstrapRunState): BootstrapCandidateRecord {
        val eligibility = state.eligibility()
        val record = state.toRecord(eligibility)
        withContext(Dispatchers.IO) {
            fileOps.ensureDirectory(state.evidenceDir)
            fileOps.writeRecord(File(state.evidenceDir, "record.json"), record.toJson().toString(2))
        }
        return record
    }

    private class BootstrapRunState(
        val request: BootstrapRunRequest,
        val evidenceDir: File,
        val workDir: File,
        val generatedAtUtc: String,
        var collection: DeviceEnvironmentCollection,
        var fixture: BootstrapFixtureSummary,
    ) {
        var candidateQuery: BootstrapCandidateQueryResult = BootstrapCandidateQueryResult(
            declaration = CapabilityQueryResult.NotQueried,
            candidates = emptyList(),
            scanFailedCodecNames = emptyList(),
            scanEnumerationFailed = false,
        )
        var selection: BootstrapEncoderSelection = BootstrapEncoderSelection(
            encoder = null,
            reason = BootstrapEncoderSelectionReason.NO_CANDIDATE,
        )
        var status: BootstrapStatus = BootstrapStatus.FAILED
        var failureStage: String? = null
        val failures = mutableListOf<String>()
        var encode: BootstrapEncodeSummary? = null
        var artifact: BootstrapArtifactCheck? = null
        var decode: BootstrapDecodeCheck? = null
        var ffmpegEnvironment: BootstrapFfmpegEnvironment? = null
        var capture: BootstrapEncoderCapture? = null
        var actualEncoder: EncoderIdentity? = null
        var tempCleanup = BootstrapTempCleanup(workDir.absolutePath, deleted = false, leftovers = emptyList())
        val notes = mutableListOf(
            "Bootstrap 候选记录仅供人工审核，不生成、不自动提升 VERIFIED。",
            "正式 VerifiedOutputRegistry 未被修改，本记录不会写入 Registry。",
            "CFR/VFR 产品语义与帧率容差阈值保持 PENDING，本记录不据此判定通过。",
        )

        fun eligibility(): BootstrapEligibility {
            val resolution = collection.resolution
            val artifact = artifact
            val decode = decode
            val encodeSummary = encode
            return BootstrapEligibilityEvaluator.evaluate(
                BootstrapEligibilityInput(
                    environmentReady = resolution is EnvironmentResolution.Ready,
                    declarationSupported = candidateQuery.declaration is CapabilityQueryResult.Supported &&
                        candidateQuery.candidates.isNotEmpty(),
                    taskId = request.taskId,
                    requestedEncoder = selection.encoder,
                    actualEncoder = actualEncoder,
                    capturedVideoCodecName = capture?.capturedVideoCodecName,
                    captureTaskId = capture?.taskId,
                    encodeSucceeded = encodeSummary != null,
                    outputProduced = (encodeSummary?.outputBytes ?: 0L) > 0L,
                    containerPassed = artifact?.containerPassed == true,
                    ptsPassed = artifact?.ptsPassed == true,
                    audioTrackMatchesPlan = artifact?.audioMatchesPlan == true,
                    ffmpegDecodePassed = decode?.passed == true,
                    tempCleanupSucceeded = tempCleanup.succeeded,
                    cancelled = status == BootstrapStatus.CANCELLED,
                    timedOut = status == BootstrapStatus.TIMEOUT || decode?.timedOut == true,
                ),
            )
        }

        fun toRecord(eligibility: BootstrapEligibility): BootstrapCandidateRecord {
            val resolution = collection.resolution
            val fingerprint = (resolution as? EnvironmentResolution.Ready)?.fingerprint
            return BootstrapCandidateRecord(
                taskId = request.taskId,
                generatedAtUtc = generatedAtUtc,
                status = status,
                eligibilityReasons = eligibility.reasons,
                build = request.buildInfo,
                device = collection.device,
                environmentResolution = resolutionName(resolution),
                environmentFingerprint = fingerprint,
                media3Version = MediaLibraryInfo.VERSION,
                pipelineVersion = CompositionPipelineVersion.CURRENT,
                spec = request.spec,
                mode = request.mode,
                fixture = fixture,
                declarationQuery = candidateQuery.declarationSummary,
                candidateEncoders = candidateQuery.candidates,
                requestedEncoderName = request.requestedEncoderName,
                requestedEncoder = selection.encoder,
                requestedSelectionReason = selection.reason.name,
                actualEncoder = actualEncoder,
                actualCapture = capture,
                failureStage = failureStage,
                failures = failures.distinct(),
                encode = encode,
                artifact = artifact,
                decode = decode,
                ffmpegEnvironment = ffmpegEnvironment,
                tempCleanup = tempCleanup,
                notes = notes,
            )
        }
    }

}

internal fun captureBootstrapBuildInfo(
    context: Context,
    gitHeadSha: String,
    workingTreeDirty: Boolean?,
): BootstrapBuildInfo {
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
    val apk = File(context.applicationInfo.sourceDir)
    return BootstrapBuildInfo(
        gitHeadSha = gitHeadSha,
        workingTreeDirty = workingTreeDirty,
        apkSha256 = apk.takeIf { it.isFile }?.let { sha256Hex(it) },
        versionName = packageInfo.versionName,
        versionCode = packageInfo.longVersionCode.toInt(),
    )
}

internal fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString(separator = "") { byte ->
        (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
    }
}

private fun resolutionName(resolution: EnvironmentResolution): String = when (resolution) {
    EnvironmentResolution.Pending -> "Pending"
    EnvironmentResolution.Incomplete -> "Incomplete"
    is EnvironmentResolution.Ready -> "Ready"
}
