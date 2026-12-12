package com.pockt48.lrc_to_cc_video.experiment

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Re-time B's no-B-frame AVC samples on device. These silent clips test cadence only. */
class CompositionFixtureTest {
    @Test
    fun prepareSilentInputs() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("fixtures104") == "yes")
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "g104")
        for (fps in listOf(20, 24, 60)) {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(File(dir, "b.mp4").path)
                val index = (0 until extractor.trackCount).first {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == "video/avc"
                }
                extractor.selectTrack(index)
                val file = File(dir, "silent$fps.mp4")
                check(file.createNewFile())
                val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    val format = extractor.getTrackFormat(index)
                    format.setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                    if (fps == 24) muxer.setOrientationHint(90)
                    val track = muxer.addTrack(format)
                    val buffer = ByteBuffer.allocateDirect(2 * 1024 * 1024)
                    val info = MediaCodec.BufferInfo()
                    muxer.start()
                    repeat(fps * 6) { frame ->
                        buffer.clear()
                        val bytes = extractor.readSampleData(buffer, 0)
                        check(bytes > 0)
                        val key = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                        info.set(0, bytes, frame * 1_000_000L / fps, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                        muxer.writeSampleData(track, buffer, info)
                        check(extractor.advance())
                    }
                    muxer.stop()
                } finally {
                    muxer.release()
                }
            } finally {
                extractor.release()
            }
        }
    }
}
