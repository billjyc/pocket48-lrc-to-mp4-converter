package com.pockt48.lrc_to_cc_video.data.video

import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.engine.CompositionPlan
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 10.5 §8 音频兼容性：非 AAC 音轨走真实元数据读取与导出入口时的产品行为。
 *
 * 产品口径（见 [VideoMetadata.supportedForComposition] 注释）：非 SDR H.264/AAC **允许导入**，
 * 面板提示「当前格式的合成支持待验证」，但完整合成入口必须明确拒绝，不静默转码或降级。
 * 本用例只读生产代码与设备上的真实夹具，不修改任何产品逻辑。
 *
 * 夹具：`files/g104/mp3audio_10s.mp4`（h264 + mp3）、`files/g104/long_30m.mp4`（h264 + aac）；
 * 设备上缺失时自动从测试 APK 资源（`docs/optimization/phase-10.5/fixtures`）解压到该目录。
 */
@RunWith(AndroidJUnit4::class)
class VideoFormatCompatibilityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
    private val reader = VideoMetadataReader(context)
    private val dir = File(context.filesDir, "g104")

    @Test
    fun mp3AudioTrackIsImportedButRejectedByBothPlanGates() = runBlocking {
        val file = fixture("mp3audio_10s.mp4")
        val metadata = reader.readFile(file)
        // instrument 不转发 stdout，取证统一走 logcat（tag=FormatCompat）。
        Log.i(
            TAG,
            "mp3 fixture videoMime=${metadata.videoMime} audioMime=${metadata.audioMime} " +
                "durationUs=${metadata.durationUs} size=${metadata.sizeBytes} " +
                "supportedForComposition=${metadata.supportedForComposition}",
        )

        // 1) 导入不拦：真实轨道解析能识别 mp4 内的 mp3 音轨，素材本身可读可用。
        assertEquals(VideoMetadata.MIME_VIDEO_AVC, metadata.videoMime)
        assertNotNull("未读到音轨，夹具可能已被替换成无音轨文件", metadata.audioMime)
        assertNotEquals(
            "夹具音轨是 AAC，无法验证非 AAC 分支",
            VideoMetadata.MIME_AUDIO_AAC,
            metadata.audioMime,
        )
        assertTrue("音轨未被识别为有音频", metadata.hasAudio)
        assertTrue("时长异常：${metadata.durationUs}", metadata.durationUs in 9_000_000..11_000_000)

        // 2) 合成分支必须明确拒绝，且提示可定位。
        assertFalse("非 AAC 音轨不应被标记为支持合成", metadata.supportedForComposition)
        val asset = asset(file, metadata)

        val planError = assertThrows(IllegalArgumentException::class.java) {
            ExportPlan(timeline(10_000), style(), clip(), video = asset)
        }
        Log.i(TAG, "export plan rejection: ${planError.message}")
        assertTrue(
            "导出入口提示不可定位：${planError.message}",
            planError.message.orEmpty().contains("不是 SDR H.264/AAC"),
        )

        val compositionError = assertThrows(IllegalArgumentException::class.java) {
            CompositionPlan.of(clip(), style(), metadata, videoStartUs = 0)
        }
        Log.i(TAG, "composition plan rejection: ${compositionError.message}")
        assertTrue(
            "合成计划提示不可定位：${compositionError.message}",
            compositionError.message.orEmpty().contains("素材不支持合成"),
        )

        // 3) 合成分支被拒不影响纯弹幕：同一素材显式选纯弹幕仍可提交。
        val pure = ExportPlan(
            timeline(10_000),
            style(),
            clip(),
            video = asset,
            mode = ExportMode.PureDanmu,
        )
        assertEquals(ExportMode.PureDanmu, pure.mode)
        assertEquals(ExportAudioTrack.PureDanmu, pure.audio)
    }

    @Test
    fun aacFixtureStillPassesTheCompositionGate() = runBlocking {
        val file = fixture("long_30m.mp4")
        val metadata = reader.readFile(file)
        println(
            "aac fixture metadata videoMime=${metadata.videoMime} audioMime=${metadata.audioMime} " +
                "supportedForComposition=${metadata.supportedForComposition}",
        )
        Log.i(
            TAG,
            "aac fixture videoMime=${metadata.videoMime} audioMime=${metadata.audioMime} " +
                "supportedForComposition=${metadata.supportedForComposition}",
        )
        assertEquals(VideoMetadata.MIME_AUDIO_AAC, metadata.audioMime)
        assertTrue(metadata.supportedForComposition)

        val plan = ExportPlan(timeline(10_000), style(), clip(), video = asset(file, metadata))
        assertEquals(ExportMode.Composition, plan.mode)
        assertEquals(ExportAudioTrack.Original, plan.audio)
        assertTrue(
            "AAC 素材应保持音轨直通",
            CompositionPlan.of(clip(), style(), metadata, videoStartUs = 0).keepAudio,
        )
    }

    /**
     * 夹具优先用设备上 `files/g104/` 的既有文件；缺失时从测试 APK 资源（10.5 合成夹具）解出，
     * 保证用例在标准 Gradle 流程（安装→运行→卸载）里自包含。
     */
    private fun fixture(name: String): File {
        val file = File(dir, name)
        if (!file.isFile) {
            dir.mkdirs()
            testAssets.open(name).use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
        }
        check(file.isFile) { "缺少夹具 ${file.absolutePath}：请先推送到 files/g104/" }
        return file
    }

    private fun asset(file: File, metadata: VideoMetadata) = VideoAsset(
        id = "format-fixture-${file.nameWithoutExtension}",
        fingerprint = "0".repeat(32),
        access = VideoAssetAccess.Uri(Uri.fromFile(file).toString()),
        metadata = metadata,
    )

    private fun timeline(durationMs: Long): List<Comment> = List((durationMs / 2_000).toInt()) { index ->
        Comment(index * 2_000L + 400, "观众 ${index % 7}", "格式兼容用例 Clip $index")
    }

    private fun style() = VideoStyle(
        size = VideoSize.MEDIUM,
        background = 0xff00ff00.toInt(),
        text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
        solidRegion = NormalizedRect(0.05f, 0.1f, 0.95f, 0.9f),
    )

    private fun clip() = ExportClip(0, 10_000_000, true, VideoStyle.FPS)

    private companion object {
        const val TAG = "FormatCompat"
    }
}
