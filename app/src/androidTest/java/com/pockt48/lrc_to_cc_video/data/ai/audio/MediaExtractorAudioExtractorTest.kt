package com.pockt48.lrc_to_cc_video.data.ai.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionErrorCode
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionException
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 真机/模拟器上验证 MediaExtractor + MediaMuxer 的真实 AAC 无损封装。
 * 夹具来自 docs/optimization/phase-10.5/fixtures（通过 androidTest assets 挂载）。
 * 当前提交环境无连接设备，本测试随 assembleDebugAndroidTest 编译但未执行。
 */
@RunWith(AndroidJUnit4::class)
class MediaExtractorAudioExtractorTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext: Context = InstrumentationRegistry.getInstrumentation().context

    @Test
    fun extractsAacMonoStereoAndNormalizesTimeline() = runBlocking {
        val extractor = MediaExtractorAudioExtractor(context, Dispatchers.IO)
        val aac = copyAsset("drift_30s.mp4", "drift_source.mp4", durationUs = 30_000_000L)
        val output = File(context.cacheDir, "drift_audio.m4a")
        if (output.exists()) output.delete()
        try {
            val result = extractor.extract(aac, output)
            assertEquals(44100, result.sampleRateHz)
            assertEquals(2, result.channelCount)
            assertTrue(result.durationMs in 29_900L..30_100L)
            assertEquals(0L, result.audioOffsetMs)
            assertTrue(output.isFile && output.length() > 0L)
            assertEquals(output.length(), result.outputBytes)
            val description = describe(output)
            assertEquals(1, description.trackCount)
            assertEquals(AI_AAC_MIME, description.mime)
            assertEquals(aac.metadata.sizeBytes, aac.accessFile().length())
        } finally {
            output.delete()
        }
    }

    @Test
    fun extractsAacWithNonZeroAudioStartOffset() = runBlocking {
        val extractor = MediaExtractorAudioExtractor(context, Dispatchers.IO)
        val hole = copyAsset("hole_10s.mp4", "hole_source.mp4", durationUs = 10_066_667L)
        val output = File(context.cacheDir, "hole_audio.m4a")
        if (output.exists()) output.delete()
        try {
            val result = extractor.extract(hole, output)
            assertEquals(44100, result.sampleRateHz)
            assertEquals(2, result.channelCount)
            // 夹具音频轨起点约 1476.009ms。
            assertTrue("offset=${result.audioOffsetMs}", result.audioOffsetMs in 1370L..1580L)
            assertTrue(result.durationMs in 8_400L..8_700L)
            assertEquals(output.length(), result.outputBytes)
            val description = describe(output)
            assertEquals(AI_AAC_MIME, description.mime)
            assertEquals(1, description.trackCount)
        } finally {
            output.delete()
        }
    }

    @Test
    fun rejectsNoAudioAndUnsupportedCodecWithoutLeavingOutput() = runBlocking {
        val extractor = MediaExtractorAudioExtractor(context, Dispatchers.IO)
        val noAudio = copyAsset("noaudio_10s.mp4", "noaudio_source.mp4", durationUs = 10_066_667L)
        val noAudioOut = File(context.cacheDir, "noaudio_audio.m4a")
        val noAudioError = runCatching { extractor.extract(noAudio, noAudioOut) }.exceptionOrNull()
        assertTrue(noAudioError is AiAudioExtractionException)
        assertEquals(AiAudioExtractionErrorCode.NoAudioTrack, (noAudioError as AiAudioExtractionException).code)
        assertFalse(noAudioOut.exists())

        val mp3 = copyAsset("mp3audio_10s.mp4", "mp3_source.mp4", durationUs = 10_066_667L)
        val mp3Out = File(context.cacheDir, "mp3_audio.m4a")
        val mp3Error = runCatching { extractor.extract(mp3, mp3Out) }.exceptionOrNull()
        assertTrue(mp3Error is AiAudioExtractionException)
        assertEquals(AiAudioExtractionErrorCode.UnsupportedAudioCodec, (mp3Error as AiAudioExtractionException).code)
        assertFalse(mp3Out.exists())
    }

    private fun copyAsset(assetName: String, targetName: String, durationUs: Long): VideoAsset {
        val target = File(context.cacheDir, targetName)
        testContext.assets.open(assetName).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        val metadata = VideoMetadata(
            displayName = assetName,
            durationUs = durationUs,
            rotationDegrees = 0,
            displayWidth = 1280,
            displayHeight = 720,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = "video/avc",
            audioMime = "audio/mp4a-latm",
            hasAudio = true,
            sizeBytes = target.length(),
            hdr = false,
            seekable = true,
            modifiedMs = target.lastModified(),
        )
        return VideoAsset(
            id = targetName,
            fingerprint = "test-$targetName-${target.length()}",
            access = VideoAssetAccess.File(target.absolutePath),
            metadata = metadata,
        )
    }

    private fun VideoAsset.accessFile(): File = File((access as VideoAssetAccess.File).path)

    private data class Description(val trackCount: Int, val mime: String)

    private fun describe(file: File): Description {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var audioMime = ""
            var count = 0
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    count++
                    if (audioMime.isEmpty()) audioMime = mime
                }
            }
            return Description(count, audioMime)
        } finally {
            extractor.release()
        }
    }
}
