package com.pockt48.lrc_to_cc_video.data.export

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B-04 产物验证真机测试：损坏产物必须 Fail Closed，正常产物必须通过完整解码验证。
 *
 * 覆盖 GitHub Issue #12：FFmpeg 完整解码加入 `-xerror` 并检查错误级日志，
 * 不因退出码为 0 而放行解码错误；正常解码的错误级日志必须为空。
 */
@RunWith(AndroidJUnit4::class)
class ExportArtifactVerifierTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context
    private val ffmpeg = FfmpegEngine()
    private val verifier = ExportArtifactVerifier(ffmpeg)

    private fun plan() = ExportPlan(
        timeline = listOf(Comment(0, "观众", "验证")),
        style = VideoStyle(size = VideoSize.MEDIUM, durationMs = 2_000),
        clip = ExportClip(0, 2_000_000, true, 30),
    )

    @Test
    fun corruptArtifactFailsContainerAndFullDecodeVerification() = runBlocking {
        val corrupt = File(context.cacheDir, "corrupt-${UUID.randomUUID()}.mp4")
        try {
            corrupt.writeBytes(ByteArray(64 * 1024) { index -> (index * 31).toByte() })
            val result = verifier.verify(corrupt, plan(), OutputSpec(640, 360, 30))
            assertFalse("损坏产物不得通过容器验证：${result.failures}", result.containerPassed)
            assertFalse("损坏产物不得通过完整解码验证：${result.failures}", result.decodePassed)
            assertFalse(result.passed)
        } finally {
            corrupt.delete()
        }
    }

    @Test
    fun cleanArtifactFullDecodeHasNoErrorLogs() = runBlocking {
        // Issue #12：`-v error` 下干净解码的错误级日志必须为空，`-xerror` 不应对正常产物产生误判。
        val clean = File(context.cacheDir, "clean-${UUID.randomUUID()}.mp4")
        try {
            testContext.assets.open("noaudio_10s.mp4").use { input ->
                clean.outputStream().use { input.copyTo(it) }
            }
            val command = listOf("-v", "error", "-xerror", "-i", clean.absolutePath, "-f", "null", "-")
            val outcome = ffmpeg.execute(command)
            assertTrue("正常产物完整解码应成功：returnCode=${outcome.returnCodeValue}", outcome.succeeded)
            assertFalse(outcome.cancelled)
            assertTrue(
                "正常产物完整解码不应产生错误级日志：${outcome.tailLogs}",
                outcome.tailLogs.none { it.isNotBlank() },
            )
        } finally {
            clean.delete()
        }
    }

    @Test
    fun corruptedStreamIsNotReleasedByZeroExitCodeAlone() = runBlocking {
        // Issue #12：容器可打开但视频流损坏时，解码错误不得仅凭退出码被放行。
        val corrupted = File(context.cacheDir, "corrupt-stream-${UUID.randomUUID()}.mp4")
        try {
            val bytes = testContext.assets.open("noaudio_10s.mp4").use { it.readBytes() }
            // 保留头部（含 moov），从 20% 起大面积破坏 mdat，制造「可打开但解码出错」的夹具。
            val head = (bytes.size * 0.2).toInt()
            for (index in head until bytes.size step 3) bytes[index] = 0
            corrupted.writeBytes(bytes)

            val result = verifier.verify(corrupted, plan(), OutputSpec(640, 360, 30))
            assertFalse(
                "视频流损坏的产物不得通过：${result.failures}",
                result.passed,
            )
            assertTrue(
                "必须捕获到解码失败或容器失败：${result.failures}",
                result.failures.isNotEmpty(),
            )
        } finally {
            corrupted.delete()
        }
    }
}
