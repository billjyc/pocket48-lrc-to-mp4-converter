package com.pockt48.lrc_to_cc_video.experiment

import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.abs
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Verify a short range against the original on-device MP4 without copying the long replay. */
class AacPacketTest {
    private data class Packet(val ptsUs: Long, val digest: ByteArray)

    @Test
    fun preservesAacPayloadAndSourceClock() {
        val args = InstrumentationRegistry.getArguments()
        val id = args.getString("aac1041")
        assumeTrue(id != null)
        val source = args.getString("source", "long")
        require(id!!.matches(Regex("[a-zA-Z0-9_]+")) && source.matches(Regex("[a-zA-Z0-9_]+")))
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "g104")
        val startUs = args.getString("startUs", "2900123456").toLong()
        val durationUs = args.getString("durationMs", "6000").toLong() * 1000L
        require(durationUs in 1..30_000_000L)
        val expected = packets(File(dir, "$source.mp4"), startUs, startUs + durationUs)
        val actual = packets(File(dir, "$id-result.mp4"), 0L, Long.MAX_VALUE)
        check(expected.isNotEmpty() && expected.size == actual.size) {
            "expected=${expected.size} actual=${actual.size}"
        }
        val errorUs = expected.indices.maxOf { i ->
            check(expected[i].digest.contentEquals(actual[i].digest)) { "packet $i differs" }
            abs(expected[i].ptsUs - actual[i].ptsUs)
        }
        Log.i("Gate104", "$id AAC packets=${actual.size} firstUs=${actual.first().ptsUs} maxErrorUs=$errorUs")
        check(errorUs <= 100)
    }

    private fun packets(file: File, startUs: Long, endUs: Long): List<Packet> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            extractor.selectTrack((0 until extractor.trackCount).single {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm"
            })
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val buffer = ByteBuffer.allocate(65536)
            val sha = MessageDigest.getInstance("SHA-256")
            return buildList {
                while (extractor.sampleTime in 0 until endUs) {
                    val ptsUs = extractor.sampleTime
                    if (ptsUs >= startUs) {
                        check(size < 4096)
                        buffer.clear()
                        val bytes = extractor.readSampleData(buffer, 0)
                        check(bytes > 0)
                        sha.update(buffer.array(), 0, bytes)
                        add(Packet(ptsUs - startUs, sha.digest()))
                    }
                    if (!extractor.advance()) break
                }
            }
        } finally {
            extractor.release()
        }
    }
}
