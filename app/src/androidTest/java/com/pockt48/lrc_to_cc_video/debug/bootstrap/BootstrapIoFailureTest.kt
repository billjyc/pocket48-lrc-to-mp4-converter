package com.pockt48.lrc_to_cc_video.debug.bootstrap

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Issue #13：Bootstrap 预备与归档 IO 异常必须形成统一失败记录，不得产生合格候选。 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class BootstrapIoFailureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugBootstrapEntryPoint::class.java)
    }
    private val buildInfo by lazy { captureBootstrapBuildInfo(context, "io-failure-test", true) }
    private val compositionFixture: File by lazy {
        val target = File(context.cacheDir, "bootstrap-io-fixtures/sample_h264_aac.mp4")
        target.parentFile?.mkdirs()
        if (!target.isFile || sha256Hex(target) != BootstrapTestSamples.FIXTURE_SHA256) {
            instrumentation.context.assets.open(BootstrapTestSamples.FIXTURE_ASSET).use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            }
        }
        target
    }

    private fun runner(fileOps: BootstrapFileOps, collector: DeviceEnvironmentCollector? = null) =
        BootstrapRunner(
            context = context,
            environmentCollector = collector ?: entry.deviceEnvironmentCollector(),
            declarationQuery = entry.declarationCapabilityQuery(),
            ffmpeg = entry.ffmpegEngine(),
            fileOps = fileOps,
        )

    private fun request(
        taskId: String,
        mode: ExportMode = ExportMode.PureDanmu,
    ) = BootstrapRunRequest(
        taskId = taskId,
        spec = OutputSpec(1280, 720, 30),
        mode = mode,
        compositionFixtureFile = if (mode == ExportMode.Composition) compositionFixture else null,
        buildInfo = buildInfo,
    )

    private fun uniqueTask(prefix: String) = "$prefix-${System.currentTimeMillis()}-${taskCounter++}"

    @Test
    fun evidenceDirectoryCreationFailureReturnsUnifiedFailedRecord() = runBlocking {
        val taskId = uniqueTask("bootstrap-io-evidence")
        val ops = BootstrapFileOps(
            ensureDirectory = { throw IOException("inject evidence directory failure") },
        )
        val submitter = runner(ops)

        val record = submitter.run(request(taskId))

        assertEquals(BootstrapStatus.FAILED, record.status)
        assertFalse(record.eligibleForVerifiedReview)
        assertEquals("prepare-evidence", record.failureStage)
        assertTrue(record.failures.any { it.startsWith("prepare-evidence-error:IOException") })
        assertTrue(record.failures.any { it.startsWith("archive-record-error:IOException") })
        assertNull(record.artifact)
        assertNull(record.encode)
        assertTrue(record.tempCleanup.succeeded)
    }

    @Test
    fun workDirectoryCreationFailureArchivesUnifiedFailedRecord() = runBlocking {
        val taskId = uniqueTask("bootstrap-io-work")
        val ops = BootstrapFileOps(
            resetDirectory = { throw IOException("inject work directory failure") },
        )
        val submitter = runner(ops)

        val record = submitter.run(request(taskId))

        assertEquals(BootstrapStatus.FAILED, record.status)
        assertFalse(record.eligibleForVerifiedReview)
        assertEquals("prepare-work", record.failureStage)
        assertTrue(record.failures.any { it.startsWith("prepare-work-error:IOException") })
        assertNull(record.artifact)
        assertTrue(record.tempCleanup.succeeded)
        val archived = File(submitter.evidenceDirectory(taskId), "record.json")
        assertTrue("工作目录失败仍应归档统一失败记录", archived.isFile)
        val json = JSONObject(archived.readText())
        assertEquals("FAILED", json.getString("status"))
        assertEquals("prepare-work", json.getString("failureStage"))
        assertFalse(json.getJSONObject("humanReview").getBoolean("eligibleForVerifiedReview"))
    }

    @Test
    fun fixtureReadFailureProducesFailedRecordAndCleansTemp() = runBlocking {
        val taskId = uniqueTask("bootstrap-io-fixture")
        val ops = BootstrapFileOps(
            hashFile = { throw IOException("inject fixture read failure") },
        )
        val submitter = runner(ops)

        val record = submitter.run(request(taskId, ExportMode.Composition))

        assertEquals(BootstrapStatus.FAILED, record.status)
        assertFalse(record.eligibleForVerifiedReview)
        assertEquals("prepare-fixture", record.failureStage)
        assertTrue(record.failures.any { it.startsWith("prepare-fixture-error:IOException") })
        assertNull(record.artifact)
        assertTrue(record.tempCleanup.succeeded)
        assertTrue(File(submitter.evidenceDirectory(taskId), "record.json").isFile)
    }

    @Test
    fun recordArchiveWriteFailureReturnsFailedRecordWithoutCandidate() = runBlocking {
        val taskId = uniqueTask("bootstrap-io-record")
        val ops = BootstrapFileOps(
            writeRecord = { _, _ -> throw IOException("inject record archive failure") },
        )
        val submitter = runner(
            ops,
            collector = object : DeviceEnvironmentCollector {
                override suspend fun collect() = DeviceEnvironmentCollection(
                    DeviceIdentity("test", "test", 31),
                    EnvironmentResolution.Incomplete,
                )
            },
        )

        val record = submitter.run(request(taskId))

        assertEquals(BootstrapStatus.FAILED, record.status)
        assertFalse(record.eligibleForVerifiedReview)
        assertEquals("archive", record.failureStage)
        assertTrue(record.failures.any { it.startsWith("archive-error:IOException") })
        assertNull(record.artifact)
        assertTrue(record.tempCleanup.succeeded)
    }

    @Test
    fun artifactCopyFailureMarksArchiveStageAndCleansTemp() = runBlocking {
        val taskId = uniqueTask("bootstrap-io-artifact")
        val ops = BootstrapFileOps(
            copyArtifact = { _, _ -> throw IOException("inject artifact archive failure") },
        )
        val submitter = runner(ops)

        val record = submitter.run(request(taskId))

        assertEquals(BootstrapStatus.FAILED, record.status)
        assertFalse(record.eligibleForVerifiedReview)
        assertEquals("archive-artifact", record.failureStage)
        assertTrue(record.failures.any { it.startsWith("archive-artifact-error:IOException") })
        assertNull(record.artifact)
        assertTrue(record.tempCleanup.succeeded)
        assertFalse(File(submitter.evidenceDirectory(taskId), "artifact.mp4").exists())
        val archived = File(submitter.evidenceDirectory(taskId), "record.json")
        assertTrue(archived.isFile)
        val json = JSONObject(archived.readText())
        assertEquals("FAILED", json.getString("status"))
        assertFalse(json.getJSONObject("humanReview").getBoolean("eligibleForVerifiedReview"))
    }

    private companion object {
        var taskCounter = 0
    }
}
