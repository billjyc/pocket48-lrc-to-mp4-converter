package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.debug.B05PublishGate
import com.pockt48.lrc_to_cc_video.debug.DebugCapabilityEntryPoint
import com.pockt48.lrc_to_cc_video.debug.bootstrap.BootstrapTestSamples
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UX-03-03-B-05 多设备联合验收取证用例（仅 instrumentation，仅由参数驱动）。
 *
 * 通过真实生产引擎（Legacy/Media3 纯弹幕、Media3 完整合成）执行导出，随后使用
 * 生产 [ExportArtifactVerifier.inspectContainer]、与生产一致参数的设备端 FFmpeg 完整解码、
 * 真实 [GalleryPublisher] 相册发布，并记录各阶段耗时、内存/热状态、临时文件清理及
 * 实际编码器身份。产物 JSON 仅作为待人工审核证据，不写入正式 VerifiedOutputRegistry。
 *
 * 实现方式说明：生产 `ExportArtifactVerifier.verify` 内部串行执行容器扫描与完整解码，
 * 为拆分记录「扫描耗时 / 完整解码耗时」两阶段，本用例直接复用其 `inspectContainer`
 * 与相同 FFmpeg 命令（`-v error -xerror -i <file> -f null -`）及 [ExportDecodeEvaluator]；
 * 完整 `verify` 路径另由 [ExportArtifactVerifierTest] 覆盖。
 */
@RunWith(AndroidJUnit4::class)
class B05AcceptanceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args = InstrumentationRegistry.getArguments()

    @Test
    fun runExportCell() = runBlocking {
        val id = args.getString("b05Id")
        assumeTrue("b05Id 参数缺失，跳过 B-05 取证用例", id != null)
        val taskId = requireNotNull(id).also {
            require(it.matches(Regex("[a-zA-Z0-9_-]+"))) { "b05Id 只允许字母数字下划线连字符" }
        }
        val width = args.getString("b05Width")?.toIntOrNull() ?: 1280
        val height = args.getString("b05Height")?.toIntOrNull() ?: 720
        val fps = args.getString("b05Fps")?.toIntOrNull() ?: 30
        val durationMs = args.getString("b05DurationMs")?.toLongOrNull() ?: 2_000L
        val startUs = args.getString("b05StartUs")?.toLongOrNull() ?: 0L
        val mode = when (args.getString("b05Mode") ?: "puredanmu") {
            "composition" -> ExportMode.Composition
            else -> ExportMode.PureDanmu
        }
        val engineKind = when (args.getString("b05Engine") ?: "media3") {
            "legacy" -> ExportEngineKind.Legacy
            else -> ExportEngineKind.Media3
        }
        val path = when (args.getString("b05Path") ?: "B") {
            "A" -> "A"
            else -> "B"
        }
        val keepAudio = (args.getString("b05KeepAudio") ?: "yes") != "no"
        val sourceName = args.getString("b05Source") ?: "drift_30s.mp4"
        val evidenceRef = args.getString("b05EvidenceRef")
            ?: "docs/optimization/ux-03-03-b-05/evidence/perf/$taskId/result.json"
        val archiveArtifact = args.getString("b05ArchiveArtifact") == "yes"
        val sampleIntervalMs = args.getString("b05SampleIntervalMs")?.toLongOrNull() ?: 1_000L
        val spec = OutputSpec(width, height, fps)
        require(!(engineKind == ExportEngineKind.Legacy && mode == ExportMode.Composition)) {
            "Legacy 引擎不支持完整合成"
        }

        val entry = EntryPointAccessors.fromApplication(
            context.applicationContext,
            DebugCapabilityEntryPoint::class.java,
        )
        val collection = entry.deviceEnvironmentCollector().collect()
        val fingerprint = (collection.resolution as? EnvironmentResolution.Ready)?.fingerprint
        val declaration = entry.declarationCapabilityQuery().query(spec)
        val scan = scanAvcSurfaceEncoders()

        val fixtureDir = File(context.cacheDir, "b05-fixtures").apply { mkdirs() }
        val fixture = if (mode == ExportMode.Composition) {
            val target = File(fixtureDir, sourceName.substringAfterLast('/'))
            if (!target.isFile) {
                instrumentation.context.assets.open(sourceName).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
            target
        } else {
            null
        }
        val fixtureMetadata = fixture?.let { BootstrapTestSamples.readMetadata(it) }

        val expectedCodecName = when {
            path == "B" -> null
            else -> args.getString("b05ExpectedEncoder")
                ?: scan.encoders.firstOrNull()?.info?.name
        }
        require(path == "B" || expectedCodecName != null) { "路径 A 缺少可用期望编码器" }

        val timeline = List(((durationMs / 2_000).toInt()).coerceAtLeast(1)) { index ->
            Comment(
                timeMs = index * 2_000L + 400,
                nickname = "观众 ${index % 9}",
                message = "B-05 联合验收 clip ${index % 7} 🍋",
            )
        }
        val style = VideoStyle(
            size = BootstrapTestSamples.frameSize(spec),
            background = VideoStyle.GREEN,
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
            durationMs = ((durationMs + 999) / 1_000).toInt(),
            videoRegion = NormalizedRect.Full,
            videoFitMode = VideoFitMode.Fit,
            videoKeepAudio = keepAudio,
        )
        val clip = ExportClip(startUs, startUs + durationMs * 1_000, keepContext = true, frameRateFps = fps)
        val videoAsset = if (mode == ExportMode.Composition) {
            val source = requireNotNull(fixture)
            val metadata = requireNotNull(fixtureMetadata)
            VideoAsset(
                id = "b05-source-${source.name}",
                fingerprint = sha256Hex(source).take(32),
                access = VideoAssetAccess.File(source.absolutePath),
                metadata = metadata,
            )
        } else {
            null
        }
        val plan = ExportPlan(
            timeline = timeline,
            style = style,
            clip = clip,
            projectName = "B-05 联合验收",
            video = videoAsset,
            mode = mode,
        )
        val control = ExportEncoderControl(taskId = taskId, expectedCodecName = expectedCodecName)
        val output = File(context.cacheDir, "comments-$taskId.mp4")
        output.delete()
        val evidenceDir = File(context.filesDir, "b05-evidence/$taskId").apply { mkdirs() }

        val verifier = ExportArtifactVerifier(FfmpegEngine())
        val ffmpeg = FfmpegEngine()
        val publisher = GalleryPublisher(context)
        val engine = if (engineKind == ExportEngineKind.Legacy) {
            LegacyExportEngine()
        } else {
            Media3ExportEngine(context)
        }

        val samples = ArrayList<JSONObject>()
        val sampling = AtomicBoolean(true)
        val pipelineStart = SystemClock.elapsedRealtime()
        fun sample(label: String) {
            val elapsed = SystemClock.elapsedRealtime() - pipelineStart
            samples += JSONObject().apply {
                put("label", label)
                put("elapsedMs", elapsed)
                put("pssKb", currentMemoryInfo().totalPss)
                put("fd", fdCount())
                put("threads", threadCount())
                put("thermalStatus", thermalStatus())
                put("batteryTempC", batteryTempC())
            }
        }
        sample("baseline")
        val sampler = launch(Dispatchers.Default) {
            while (isActive && sampling.get()) {
                delay(sampleIntervalMs)
                if (!sampling.get()) break
                sample("running")
            }
        }

        var stage = "encode"
        var error: Throwable? = null
        var capture: ExportEncoderCapture? = null
        var encodeMs = 0L
        var inspectMs = 0L
        var decodeMs = 0L
        var publishMs = 0L
        var container: ExportArtifactVerifier.ContainerResult? = null
        var decodeOutcome: FfmpegEngine.Outcome? = null
        var decodeErrorLogs: List<String> = emptyList()
        var decodePassed = false
        var savedUri: Uri? = null
        var publishReadable = false
        var galleryDeleteRows = -1
        var archivedArtifact: File? = null
        var encoderFailures: List<String> = emptyList()
        var batchError: List<String> = emptyList()
        var pipelineMs = 0L
        var cleanupDeleted = false
        var outputBytes = 0L
        var outputSha: String? = null

        try {
            val encodeStart = SystemClock.elapsedRealtime()
            capture = engine.encode(output, plan, null, control) {}
            encodeMs = SystemClock.elapsedRealtime() - encodeStart
            outputBytes = output.takeIf { it.isFile }?.length() ?: 0L
            require(output.isFile && outputBytes > 0L) { "编码未产生有效文件" }

            stage = "encoder-verify"
            encoderFailures = ExportEncoderVerification.verify(control, checkNotNull(capture))

            stage = "artifact-scan"
            val scanStart = SystemClock.elapsedRealtime()
            container = verifier.inspectContainer(output, plan, spec)
            inspectMs = SystemClock.elapsedRealtime() - scanStart

            stage = "ffmpeg-full-decode"
            val command = listOf("-v", "error", "-xerror", "-i", output.absolutePath, "-f", "null", "-")
            val decodeStart = SystemClock.elapsedRealtime()
            decodeOutcome = ffmpeg.execute(command)
            decodeMs = SystemClock.elapsedRealtime() - decodeStart
            decodeErrorLogs = decodeOutcome!!.tailLogs.filter { it.isNotBlank() }
            decodePassed = ExportDecodeEvaluator.passed(
                decodeOutcome!!.succeeded,
                decodeOutcome!!.cancelled,
                decodeErrorLogs,
            )

            stage = "verify"
            val verificationFailure = B05PublishGate.failureStage(
                encoderFailures = encoderFailures,
                containerPassed = container?.passed == true,
                decodePassed = decodePassed,
            )
            if (verificationFailure != null) {
                stage = verificationFailure
                Log.i(
                    TAG,
                    "B05_VERIFICATION_FAILED task=$taskId stage=$verificationFailure " +
                        "encoderFailures=$encoderFailures containerFailures=${container?.failures} " +
                        "decodeErrorLogs=$decodeErrorLogs; skip gallery publish",
                )
            } else {
                stage = "publish"
                val safeId = taskId.replace('-', '_').take(20)
                val name = "幕刻_B05_${safeId}.mp4"
                val record = ExportJournal.Record(
                    id = taskId,
                    bytes = outputBytes,
                    outputName = name,
                    folder = OutputPreferences.DefaultFolder,
                    engine = engineKind,
                    mode = mode,
                    audio = plan.audio,
                )
                val publishStart = SystemClock.elapsedRealtime()
                val saved = publisher.publish(output, record, currentCoroutineContext()[Job] ?: error("缺少协程 Job")) {}
                publishMs = SystemClock.elapsedRealtime() - publishStart
                savedUri = Uri.parse(saved.uri)
                publishReadable = context.contentResolver.openInputStream(savedUri) != null
            }
            pipelineMs = SystemClock.elapsedRealtime() - pipelineStart

            outputSha = sha256Hex(output)
            if (archiveArtifact) {
                val target = File(evidenceDir, "artifact.mp4")
                output.copyTo(target, overwrite = true)
                archivedArtifact = target
            }
        } catch (throwable: Throwable) {
            if (throwable is CancellationException) throw throwable
            error = throwable
            Log.e(TAG, "B05 export cell failed task=$taskId stage=$stage", throwable)
        } finally {
            sampling.set(false)
            sampler.cancelAndJoin()
            sample("end")
            savedUri?.let { uri ->
                galleryDeleteRows = runCatching { context.contentResolver.delete(uri, null, null) }.getOrDefault(-1)
            }
            cleanupDeleted = if (output.exists()) output.delete() else true
            cleanupDeleted = cleanupDeleted && !output.exists()
        }

        val capturedName = capture?.capturedVideoCodecName
        val actualEncoder = capturedName?.let { name ->
            fingerprint?.avcEncoders?.firstOrNull { it.codecName == name }
                ?: scan.encoders.firstOrNull { it.info.name == name }?.let { found ->
                    EncoderIdentity(
                        codecName = found.info.name,
                        hardwareAccelerated = found.hardwareAcceleratedOrNull() ?: false,
                    )
                }
        }
        val containerPassed = container?.passed == true
        val allPassed = error == null && encoderFailures.isEmpty() && containerPassed && decodePassed &&
            savedUri != null && publishReadable && cleanupDeleted
        val baseline = samples.firstOrNull()
        val peakPss = samples.maxOfOrNull { it.optInt("pssKb") } ?: 0
        val result = JSONObject().apply {
            put("schemaVersion", 1)
            put("kind", "muke-b05-acceptance-cell")
            put("taskId", taskId)
            put("generatedAtUtc", Instant.now().toString())
            put("status", when {
                error != null -> "FAIL"
                allPassed -> "PASS"
                else -> "FAIL"
            })
            put("stage", stage)
            put("error", error?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: JSONObject.NULL)
            put("input", JSONObject().apply {
                put("spec", specJson(spec))
                put("mode", mode.name)
                put("engine", engineKind.name)
                put("path", path)
                put("durationMs", durationMs)
                put("startUs", startUs)
                put("keepAudio", keepAudio)
                put("timelineComments", timeline.size)
                put("expectedFrames", plan.frameCount)
                put("sourceFile", fixture?.name ?: JSONObject.NULL)
                put("sourceBytes", fixture?.length() ?: JSONObject.NULL)
            })
            put("device", deviceJson(collection.device))
            put("environmentResolution", collection.resolution::class.simpleName ?: collection.resolution.toString())
            put("environment", fingerprint?.let(::environmentJson) ?: JSONObject.NULL)
            put("declarationQuery", declarationSummary(declaration))
            put("candidateAvcEncoders", JSONArray(scan.encoders.map {
                encoderJson(EncoderIdentity(it.info.name, it.hardwareAcceleratedOrNull() ?: false))
            }))
            put("encoder", JSONObject().apply {
                put("path", path)
                put("expected", expectedCodecName ?: JSONObject.NULL)
                put("capturedVideo", capturedName ?: JSONObject.NULL)
                put("capturedAudio", capture?.capturedAudioCodecName ?: JSONObject.NULL)
                put("captureSource", capture?.captureSource ?: JSONObject.NULL)
                put("captureTaskId", capture?.taskId ?: JSONObject.NULL)
                put("actual", actualEncoder?.let(::encoderJson) ?: JSONObject.NULL)
                put("verificationFailures", JSONArray(encoderFailures))
            })
            put("timingsMs", JSONObject().apply {
                put("encode", encodeMs)
                put("extractorScan", inspectMs)
                put("ffmpegFullDecode", decodeMs)
                put("galleryPublish", publishMs)
                put("pipelineWall", pipelineMs)
            })
            put("artifact", JSONObject().apply {
                put("bytes", outputBytes)
                put("sha256", outputSha ?: JSONObject.NULL)
                put("archivedArtifact", archivedArtifact?.name ?: JSONObject.NULL)
            })
            put("container", JSONObject().apply {
                put("passed", containerPassed)
                put("failures", JSONArray(container?.failures ?: emptyList<String>()))
                put("codedWidth", container?.codedWidthPx ?: JSONObject.NULL)
                put("codedHeight", container?.codedHeightPx ?: JSONObject.NULL)
                put("rotationDegrees", container?.rotationDegrees ?: 0)
                put("displayWidth", container?.displayWidthPx ?: JSONObject.NULL)
                put("displayHeight", container?.displayHeightPx ?: JSONObject.NULL)
                put("expectedFrames", container?.expectedFrameCount ?: JSONObject.NULL)
                put("actualFrames", container?.actualFrameCount ?: JSONObject.NULL)
                put("missingFrames", container?.missingFrameCount ?: JSONObject.NULL)
                put("extraFrames", container?.extraFrameCount ?: JSONObject.NULL)
                put("targetDurationUs", container?.targetDurationUs ?: JSONObject.NULL)
                put("actualDurationUs", container?.actualDurationUs ?: JSONObject.NULL)
                put("ptsStats", container?.ptsStats?.let(::ptsStatsJson) ?: JSONObject.NULL)
                put("frameRateTolerancePolicy", FRAME_RATE_TOLERANCE_POLICY)
            })
            put("decode", JSONObject().apply {
                put("command", JSONArray(listOf("-v", "error", "-xerror", "-i", "<artifact>", "-f", "null", "-")))
                put("passed", decodePassed)
                put("returnCode", decodeOutcome?.returnCodeValue ?: JSONObject.NULL)
                put("elapsedMs", decodeOutcome?.elapsedMs ?: JSONObject.NULL)
                put("reportedVideoFrames", decodeOutcome?.reportedVideoFrames ?: JSONObject.NULL)
                put("reportedMediaDurationUs", decodeOutcome?.reportedMediaDurationUs ?: JSONObject.NULL)
                put("errorLogs", JSONArray(decodeErrorLogs))
                put("error", error?.message ?: JSONObject.NULL)
            })
            put("publish", JSONObject().apply {
                put("elapsedMs", publishMs)
                put("saved", savedUri != null)
                put("readable", publishReadable)
                put("galleryDeleteRows", galleryDeleteRows)
                put("folder", OutputPreferences.DefaultFolder)
            })
            put("cleanup", JSONObject().apply {
                put("tempFile", "cache/comments-$taskId.mp4")
                put("deleted", cleanupDeleted)
                put("existsAfter", output.exists())
            })
            put("memory", JSONObject().apply {
                put("baselinePssKb", baseline?.optInt("pssKb") ?: JSONObject.NULL)
                put("peakPssKb", peakPss)
                put("samples", JSONArray(samples))
            })
            put("batteryTempC", batteryTempC() ?: JSONObject.NULL)
            put("thermalStatus", thermalStatus())
            put("candidateRegistryRecord", if (allPassed && actualEncoder != null && fingerprint != null) {
                candidateRecordJson(
                    taskId = taskId,
                    spec = spec,
                    mode = mode,
                    collection = collection,
                    fingerprint = fingerprint,
                    actualEncoder = actualEncoder,
                    evidenceRef = evidenceRef,
                )
            } else {
                JSONObject.NULL
            })
        }
        File(evidenceDir, "result.json").writeText(result.toString(2))
        Log.i(TAG, "B05_RESULT task=$taskId status=${result.getString("status")} " +
            "encodeMs=$encodeMs scanMs=$inspectMs decodeMs=$decodeMs publishMs=$publishMs " +
            "bytes=$outputBytes actualEncoder=$capturedName containerPassed=$containerPassed " +
            "decodePassed=$decodePassed published=${savedUri != null} cleanup=$cleanupDeleted " +
            "failures=${container?.failures} encoderFailures=$encoderFailures error=${error?.message}")

        assertNull("导出/验证/发布失败：${error?.message}", error)
        assertTrue("编码器核验失败：$encoderFailures", encoderFailures.isEmpty())
        assertTrue("容器验证失败：${container?.failures}", containerPassed)
        assertTrue("FFmpeg 完整解码失败：$decodeErrorLogs", decodePassed)
        assertTrue("相册发布后不可读", savedUri != null && publishReadable)
        assertTrue("临时文件未清理", cleanupDeleted)
    }

    private fun ptsStatsJson(stats: ExportArtifactVerifier.PtsStats): JSONObject = JSONObject().apply {
        put("sampleCount", stats.sampleCount)
        put("firstPtsUs", stats.firstPtsUs ?: JSONObject.NULL)
        put("lastPtsUs", stats.lastPtsUs ?: JSONObject.NULL)
        put("spanUs", stats.spanUs)
        put("averageFps", stats.averageFps ?: JSONObject.NULL)
        put("minIntervalUs", stats.minIntervalUs ?: JSONObject.NULL)
        put("maxIntervalUs", stats.maxIntervalUs ?: JSONObject.NULL)
        put("meanIntervalUs", stats.meanIntervalUs ?: JSONObject.NULL)
        put("intervalDistributionUs", JSONObject().apply {
            stats.intervalDistributionUs.forEach { (interval, count) -> put(interval.toString(), count) }
        })
        put("duplicateTimestampCount", stats.duplicateTimestampCount)
        put("nonMonotonicCount", stats.nonMonotonicCount)
        put("strictlyIncreasing", stats.strictlyIncreasing)
        put("expectedFrameCount", stats.expectedFrameCount ?: JSONObject.NULL)
        put("actualFrameCount", stats.actualFrameCount)
        put("missingFrameCount", stats.missingFrameCount ?: JSONObject.NULL)
        put("extraFrameCount", stats.extraFrameCount ?: JSONObject.NULL)
        put("targetDurationUs", stats.targetDurationUs ?: JSONObject.NULL)
        put("actualDurationUs", stats.actualDurationUs ?: JSONObject.NULL)
        put("durationDeltaUs", stats.durationDeltaUs ?: JSONObject.NULL)
        put("frameRateTolerancePolicy", stats.frameRateTolerancePolicy)
    }

    private fun candidateRecordJson(
        taskId: String,
        spec: OutputSpec,
        mode: ExportMode,
        collection: com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection,
        fingerprint: DeviceEnvironmentFingerprint,
        actualEncoder: EncoderIdentity,
        evidenceRef: String,
    ): JSONObject = JSONObject().apply {
        put("schemaVersion", 1)
        put("kind", "muke-b05-candidate-verified-output-record")
        put("status", "PENDING_HUMAN_REVIEW")
        put("verified", false)
        put("taskId", taskId)
        put("note", "候选记录仅供人工审核，未写入正式 VerifiedOutputRegistry；不得自动认定 VERIFIED。")
        put("record", JSONObject().apply {
            put("device", deviceJson(collection.device))
            put("environment", environmentJson(fingerprint))
            put("encoder", encoderJson(actualEncoder))
            put("spec", specJson(spec))
            put("mode", mode.name)
            put("evidenceRef", evidenceRef)
            put("verifiedAtUtc", Instant.now().toString())
        })
    }

    private fun deviceJson(device: com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity) = JSONObject().apply {
        put("manufacturer", device.manufacturer)
        put("model", device.model)
        put("androidApi", device.androidApi)
    }

    private fun environmentJson(environment: DeviceEnvironmentFingerprint) = JSONObject().apply {
        put("buildFingerprint", environment.buildFingerprint ?: JSONObject.NULL)
        put("avcEncoders", JSONArray(environment.avcEncoders.map(::encoderJson)))
        put("media3Version", environment.media3Version ?: JSONObject.NULL)
        put("pipelineVersion", environment.pipelineVersion)
    }

    private fun encoderJson(encoder: EncoderIdentity) = JSONObject().apply {
        put("codecName", encoder.codecName)
        put("hardwareAccelerated", encoder.hardwareAccelerated)
    }

    private fun specJson(spec: OutputSpec) = JSONObject().apply {
        put("width", spec.width)
        put("height", spec.height)
        put("fps", spec.fps)
    }

    private fun declarationSummary(declaration: Any): String = when (declaration) {
        is com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult.Supported ->
            "Supported(${declaration.encoders.joinToString(",") { "${it.codecName}:${it.hardwareAccelerated}" }})"
        else -> declaration.toString()
    }

    private fun currentMemoryInfo(): Debug.MemoryInfo =
        Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }

    private fun fdCount(): Int = File("/proc/self/fd").list()?.size ?: -1

    private fun threadCount(): Int = File("/proc/self/status").readLines()
        .firstOrNull { it.startsWith("Threads:") }
        ?.substringAfter(':')?.trim()?.toIntOrNull() ?: -1

    private fun thermalStatus(): Int =
        runCatching { context.getSystemService(PowerManager::class.java)?.currentThermalStatus }.getOrNull() ?: -1

    private fun batteryTempC(): Double? {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        return if (tenths > 0) tenths / 10.0 else null
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TAG = "B05Acceptance"
    }
}
