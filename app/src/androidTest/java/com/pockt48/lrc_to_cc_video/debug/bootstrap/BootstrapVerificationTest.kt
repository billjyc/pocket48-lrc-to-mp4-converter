package com.pockt48.lrc_to_cc_video.debug.bootstrap

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.capability.BuiltinVerifiedRegistrySource
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UX-03-03-B-02.5 独立 Bootstrap 真机验证（仅 debug/androidTest）。
 *
 * - 不依赖已有 VERIFIED 记录（正式 Registry 仅含已批准内置记录），不依赖 B-04 生产捕获实现；
 * - 复用真实渲染/合成原语与设备端 FFmpeg 完整解码；证据归档到
 *   `Android/data/<debug package>/files/bootstrap-evidence/<taskId>/`；
 * - 结果永远只是待人工审核候选记录，不写入或提升正式 Registry。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class BootstrapVerificationTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugBootstrapEntryPoint::class.java)
    }
    private val runner by lazy {
        BootstrapRunner(
            context = context,
            environmentCollector = entry.deviceEnvironmentCollector(),
            declarationQuery = entry.declarationCapabilityQuery(),
            ffmpeg = entry.ffmpegEngine(),
        )
    }
    private val registry by lazy { entry.registryVersionSource() }
    private val buildInfo by lazy {
        val args = InstrumentationRegistry.getArguments()
        val gitHeadSha = args.getString("gitSha") ?: "UNKNOWN"
        val dirty = args.getString("workingTreeDirty")?.toBooleanStrictOrNull()
        captureBootstrapBuildInfo(context, gitHeadSha, dirty)
    }
    private val compositionFixture: File by lazy {
        val target = File(context.cacheDir, "bootstrap-fixtures/sample_h264_aac.mp4")
        target.parentFile?.mkdirs()
        if (!target.isFile || sha256Hex(target) != BootstrapTestSamples.FIXTURE_SHA256) {
            instrumentation.context.assets.open(BootstrapTestSamples.FIXTURE_ASSET).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        target
    }
    private var taskCounter = 0

    @Test
    fun bootstrap720p30PureDanmuIsRecordedAsPendingHumanReviewCandidate() {
        runAndAssertCandidate(OutputSpec(1280, 720, 30), ExportMode.PureDanmu)
    }

    @Test
    fun bootstrap720p30CompositionIsRecordedAsPendingHumanReviewCandidate() {
        runAndAssertCandidate(OutputSpec(1280, 720, 30), ExportMode.Composition)
    }

    @Test
    fun bootstrap1080p30PureDanmuIsRecordedAsPendingHumanReviewCandidate() {
        runAndAssertCandidate(OutputSpec(1920, 1080, 30), ExportMode.PureDanmu)
    }

    @Test
    fun bootstrap1080p30CompositionIsRecordedAsPendingHumanReviewCandidate() {
        runAndAssertCandidate(OutputSpec(1920, 1080, 30), ExportMode.Composition)
    }

    @Test
    fun requestingUnavailableEncoderFailsClosedAndCleansTemp() {
        val record = execute(
            spec = OutputSpec(1280, 720, 30),
            mode = ExportMode.PureDanmu,
            requestedEncoder = "bootstrap.no.such.encoder",
        )
        assertEquals(BootstrapStatus.FAILED, record.status)
        assertFalse(record.eligibleForVerifiedReview)
        assertNull(record.requestedEncoder)
        assertTrue(record.failures.any { it.contains("encoder-selection-failed") })
        assertFalse(File(runner.evidenceDirectory(record.taskId), "artifact.mp4").exists())
        assertTrue(record.tempCleanup.succeeded)
    }

    @Test
    fun cancelledEncodeCleansTempAndArchivesFailureEvidence() {
        val taskId = "bootstrap-cancelled-${System.currentTimeMillis()}-${taskCounter++}"
        val request = BootstrapRunRequest(
            taskId = taskId,
            spec = OutputSpec(1280, 720, 30),
            mode = ExportMode.PureDanmu,
            clipDurationUs = 8_000_000L,
            encodeTimeoutMs = 60_000L,
            decodeTimeoutMs = 60_000L,
            buildInfo = buildInfo,
        )
        runBlocking {
            val job = launch {
                runner.run(
                    request,
                    BootstrapRunHooks(
                        onEncodingStarted = { currentCoroutineContext().job.cancel() },
                    ),
                )
            }
            job.join()
            assertTrue("编码任务应被取消", job.isCancelled)
        }
        val evidenceDir = runner.evidenceDirectory(taskId)
        val json = JSONObject(File(evidenceDir, "record.json").readText())
        assertEquals("CANCELLED", json.getString("status"))
        assertEquals(taskId, json.getString("taskId"))
        assertFalse(json.getBoolean("verified"))
        assertFalse(json.getJSONObject("humanReview").getBoolean("eligibleForVerifiedReview"))
        assertTrue(json.getJSONObject("tempCleanup").getBoolean("succeeded"))
        assertFalse("取消后不应留下候选产物", File(evidenceDir, "artifact.mp4").exists())
        assertTrue(json.getJSONArray("failures").toString().contains("cancelled"))
        assertFormalRegistryUnchanged()
    }

    @Test
    fun decodeTimeoutIsRecordedAsNotEligibleAndTempIsCleaned() {
        val record = execute(
            spec = OutputSpec(1280, 720, 30),
            mode = ExportMode.PureDanmu,
            decodeTimeoutMs = 1L,
        )
        assertEquals(BootstrapStatus.TIMEOUT, record.status)
        assertFalse(record.eligibleForVerifiedReview)
        val decode = requireNotNull(record.decode)
        assertTrue(decode.timedOut)
        assertFalse(decode.passed)
        assertTrue(record.tempCleanup.succeeded)
        assertNotNull(record.artifact)
        assertTrue(File(runner.evidenceDirectory(record.taskId), "artifact.mp4").isFile)
        assertTrue(record.failures.any { it.contains("decode", ignoreCase = true) })
    }

    @Test
    fun corruptArtifactFailsContainerAndFullDecodeVerification() {
        val spec = OutputSpec(1280, 720, 30)
        val plan = BootstrapTestSamples.plan(
            spec = spec,
            mode = ExportMode.PureDanmu,
            clipDurationUs = BootstrapTestSamples.DEFAULT_CLIP_DURATION_US,
            fixtureFile = null,
            fixtureMetadata = null,
        )
        val corrupt = File(context.cacheDir, "bootstrap-corrupt-${System.currentTimeMillis()}.mp4")
        corrupt.writeBytes(ByteArray(4_096) { index -> (index % 251).toByte() })
        try {
            val verification = runBlocking {
                BootstrapArtifactVerifier(entry.ffmpegEngine()).verify(
                    file = corrupt,
                    plan = plan,
                    spec = spec,
                    decodeTimeoutMs = 10_000L,
                )
            }
            assertFalse(verification.artifact.passed)
            assertFalse(verification.artifact.containerPassed)
            assertFalse(verification.artifact.ptsPassed)
            assertFalse(verification.decode.passed)
            assertTrue(verification.artifact.failures.isNotEmpty())
            assertTrue(verification.decode.error != null || verification.decode.tailLogs.isNotEmpty())
            Log.i(TAG, "corrupt artifact failures=${verification.artifact.failures} decode=${verification.decode.error}")
        } finally {
            corrupt.delete()
        }
    }

    @Test
    fun formalVerifiedRegistryRemainsBuiltinSnapshot() {
        assertFormalRegistryUnchanged()
    }

    private fun runAndAssertCandidate(spec: OutputSpec, mode: ExportMode) {
        val record = execute(spec, mode)
        Log.i(TAG, describe(record))
        println(describe(record))
        assertEquals("期望成为待人工审核候选：${describe(record)}", BootstrapStatus.PENDING_HUMAN_REVIEW, record.status)
        assertTrue(record.eligibleForVerifiedReview)
        assertEquals("实际编码器必须与请求编码器一致", record.requestedEncoder, record.actualEncoder)
        val artifact = requireNotNull(record.artifact)
        assertTrue(artifact.passed)
        assertTrue(artifact.containerPassed)
        assertTrue(artifact.ptsPassed)
        assertTrue(artifact.audioMatchesPlan)
        assertEquals(spec.width, artifact.videoWidthPx)
        assertEquals(spec.height, artifact.videoHeightPx)
        assertEquals("video/avc", artifact.videoMime)
        val videoPts = requireNotNull(artifact.videoPts)
        assertEquals("PENDING", videoPts.frameRateTolerancePolicy)
        val decode = requireNotNull(record.decode)
        assertTrue(decode.passed)
        assertFalse("不得使用 -c copy 流复制替代完整解码", decode.streamCopy)
        assertTrue(decode.command.joinToString(" ").contains("-f null -"))
        val ffmpegEnvironment = requireNotNull(record.ffmpegEnvironment)
        assertTrue(ffmpegEnvironment.versionSucceeded)
        assertTrue(record.tempCleanup.succeeded)
        assertTrue(record.failures.isEmpty())
        assertTrue(File(runner.evidenceDirectory(record.taskId), "artifact.mp4").isFile)
    }

    private fun execute(
        spec: OutputSpec,
        mode: ExportMode,
        requestedEncoder: String? = null,
        clipDurationUs: Long = BootstrapTestSamples.DEFAULT_CLIP_DURATION_US,
        encodeTimeoutMs: Long = 120_000L,
        decodeTimeoutMs: Long = 120_000L,
    ): BootstrapCandidateRecord {
        val taskId = "bootstrap-${spec.width}x${spec.height}@${spec.fps}-" +
            "${mode.name.lowercase()}-${System.currentTimeMillis()}-${taskCounter++}"
        val request = BootstrapRunRequest(
            taskId = taskId,
            spec = spec,
            mode = mode,
            requestedEncoderName = requestedEncoder,
            compositionFixtureFile = if (mode == ExportMode.Composition) compositionFixture else null,
            clipDurationUs = clipDurationUs,
            encodeTimeoutMs = encodeTimeoutMs,
            decodeTimeoutMs = decodeTimeoutMs,
            buildInfo = buildInfo,
        )
        val record = runBlocking { runner.run(request) }
        assertEvidenceArchived(record)
        return record
    }

    private fun assertEvidenceArchived(record: BootstrapCandidateRecord) {
        val evidenceDir = runner.evidenceDirectory(record.taskId)
        val recordFile = File(evidenceDir, "record.json")
        assertTrue("证据记录未归档：${recordFile.path}", recordFile.isFile)
        val json = JSONObject(recordFile.readText())
        assertEquals(record.taskId, json.getString("taskId"))
        assertEquals(record.status.name, json.getString("status"))
        assertFalse("Bootstrap 记录不得认定 VERIFIED", json.getBoolean("verified"))
        assertTrue(json.getJSONObject("encoderIdentity").isNull("verified"))
        assertFalse(json.getJSONObject("humanReview").getBoolean("reviewed"))
        assertEquals(
            record.eligibleForVerifiedReview,
            json.getJSONObject("humanReview").getBoolean("eligibleForVerifiedReview"),
        )
        assertEquals(
            if (record.eligibleForVerifiedReview) "PENDING_HUMAN_REVIEW" else "NOT_ELIGIBLE",
            json.getJSONObject("humanReview").getString("status"),
        )
        assertFormalRegistryUnchanged()
    }

    private fun assertFormalRegistryUnchanged() {
        val snapshot = registry.currentSnapshot
        val builtIn = BuiltinVerifiedRegistrySource.builtIn().currentSnapshot
        assertEquals("正式 Registry 必须保持内置批准快照", builtIn, snapshot)
        assertEquals(1, snapshot.version.schemaVersion)
        assertEquals(BUILTIN_REGISTRY_SHA256, snapshot.version.contentHash)
    }

    private fun describe(record: BootstrapCandidateRecord): String = buildString {
        append("task=${record.taskId} status=${record.status} ")
        append("spec=${record.spec.width}x${record.spec.height}@${record.spec.fps} mode=${record.mode} ")
        append("requested=${record.requestedEncoder} actual=${record.actualEncoder} ")
        append("artifact=${record.artifact?.passed} decode=${record.decode?.passed} ")
        append("eligible=${record.eligibleForVerifiedReview} reasons=${record.eligibilityReasons} ")
        append("failures=${record.failures}")
    }

    private companion object {
        const val TAG = "BootstrapVerify"
        const val BUILTIN_REGISTRY_SHA256 = "5a07d708a4f0b38bee34c94d56eb12ccfd22479187fb6ee64827b814300abbb7"
    }
}
