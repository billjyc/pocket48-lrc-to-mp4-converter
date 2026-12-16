package com.pockt48.lrc_to_cc_video.data.export

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B-04 路径 A（Allow，已验证编码器）端到端：强制请求已验证编码器并捕获实际身份，
 * 验证 `Codec.getName()` 与请求一致（复用 B-02.5 Bootstrap 已核验的捕获机制，落地到生产引擎）。
 */
@RunWith(AndroidJUnit4::class)
class ExportEncoderCaptureTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun plan() = ExportPlan(
        timeline = listOf(Comment(0, "观众", "编码器捕获")),
        style = VideoStyle(size = VideoSize.MEDIUM, durationMs = 2_000),
        clip = ExportClip(0, 2_000_000, true, 30),
    )

    @Test
    fun forcedVerifiedEncoderIsCapturedWithMatchingIdentity() = runBlocking {
        // 取设备上实际可用的 AVC Surface 编码器作为「已验证编码器」夹具（不写入正式 Registry）。
        val candidates = scanAvcSurfaceEncoders().encoders
        assertTrue("设备无 AVC Surface 编码器", candidates.isNotEmpty())
        val expectedCodecName = candidates.first().info.name
        val output = File(context.cacheDir, "capture-${UUID.randomUUID()}.mp4")
        val control = ExportEncoderControl(taskId = "capture-task", expectedCodecName = expectedCodecName)
        try {
            val capture = Media3ExportEngine(context).encode(output, plan(), null, control) {}
            assertTrue("路径 A 必须捕获到实际编码器", capture.captured)
            assertEquals(
                "强制请求的编码器与实际捕获不一致",
                expectedCodecName,
                capture.capturedVideoCodecName,
            )
            assertEquals("capture-task", capture.taskId)
            assertTrue(output.isFile && output.length() > 0)

            val failures = ExportEncoderVerification.verify(control, capture)
            assertTrue("路径 A 身份核验应通过：$failures", failures.isEmpty())
        } finally {
            output.delete()
        }
    }

    @Test
    fun legacyPathACapturesMatchingRequestedEncoderBoundToTask() = runBlocking {
        val candidates = scanAvcSurfaceEncoders().encoders
        assertTrue("设备无 AVC Surface 编码器", candidates.isNotEmpty())
        val expectedCodecName = candidates.first().info.name
        val output = File(context.cacheDir, "legacy-capture-${UUID.randomUUID()}.mp4")
        val control = ExportEncoderControl(taskId = "legacy-task-a", expectedCodecName = expectedCodecName)
        try {
            val capture = LegacyExportEngine().encode(output, plan(), null, control) {}
            assertTrue("Legacy 路径 A 必须捕获实际编码器", capture.captured)
            assertEquals("legacy-task-a", capture.taskId)
            assertEquals(expectedCodecName, capture.requestedCodecName)
            assertEquals("路径 A 实际编码器必须与指定编码器一致", expectedCodecName, capture.capturedVideoCodecName)
            assertTrue(output.isFile && output.length() > 0)
            assertTrue(
                "Legacy 路径 A 身份核验应通过：${ExportEncoderVerification.verify(control, capture)}",
                ExportEncoderVerification.verify(control, capture).isEmpty(),
            )
        } finally {
            output.delete()
        }
    }

    @Test
    fun legacyPathBRecordsActualEncoderWithoutVerifying() = runBlocking {
        val candidates = scanAvcSurfaceEncoders().encoders.map { it.info.name }.toSet()
        val output = File(context.cacheDir, "legacy-pathb-${UUID.randomUUID()}.mp4")
        val control = ExportEncoderControl(taskId = "legacy-task-b", expectedCodecName = null)
        try {
            val capture = LegacyExportEngine().encode(output, plan(), null, control) {}
            assertTrue("Legacy 路径 B 也必须记录实际编码器", capture.captured)
            assertEquals("legacy-task-b", capture.taskId)
            assertTrue(
                "Legacy 捕获的实际编码器应来自设备编码器列表：${capture.capturedVideoCodecName}",
                capture.capturedVideoCodecName in candidates,
            )
            assertTrue("路径 B 不因核验失败", ExportEncoderVerification.verify(control, capture).isEmpty())
        } finally {
            output.delete()
        }
    }

    @Test
    fun legacyPathAWithUnavailableVerifiedEncoderFailsBeforeEncoding() = runBlocking {
        val output = File(context.cacheDir, "legacy-unavailable-${UUID.randomUUID()}.mp4")
        val control = ExportEncoderControl(taskId = "legacy-task-a", expectedCodecName = "no.such.verified.encoder")
        try {
            val error = assertThrows(IllegalStateException::class.java) {
                runBlocking { LegacyExportEngine().encode(output, plan(), null, control) {} }
            }
            assertTrue(
                "路径 A 指定编码器不可用时应明确失败：${error.message}",
                error.message.orEmpty().contains("已验证编码器"),
            )
            assertFalse("失败时不应留下产物", output.exists())
        } finally {
            output.delete()
        }
    }

    @Test
    fun media3PathBRecordsActualEncoderWithoutVerifying() = runBlocking {
        val output = File(context.cacheDir, "media3-pathb-${UUID.randomUUID()}.mp4")
        val control = ExportEncoderControl(taskId = "media3-task-b", expectedCodecName = null)
        try {
            val capture = Media3ExportEngine(context).encode(output, plan(), null, control) {}
            assertTrue("Media3 路径 B 应记录实际编码器", capture.captured)
            assertEquals("media3-task-b", capture.taskId)
            assertTrue(ExportEncoderVerification.verify(control, capture).isEmpty())
        } finally {
            output.delete()
        }
    }

    @Test
    fun mismatchedCaptureFailsVerification() {
        val control = ExportEncoderControl(taskId = "capture-task", expectedCodecName = "verified-codec")
        val capture = ExportEncoderCapture(
            taskId = "capture-task",
            requestedCodecName = "verified-codec",
            capturedVideoCodecName = "different-codec",
            capturedAudioCodecName = null,
            captureSource = "fixture",
        )
        val failures = ExportEncoderVerification.verify(control, capture)
        assertFalse(failures.isEmpty())
        assertTrue(failures.any { it.startsWith("actual-encoder-differs-from-expected") })
    }
}
