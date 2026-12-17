package com.pockt48.lrc_to_cc_video.data.ai.audio

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionErrorCode
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionException
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionProgress
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiAudioTrackCoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val asset = asset(durationUs = 901_000_000L, sizeBytes = 100L)

    @Test
    fun extractsStereoAacNormalizesNonZeroStartAndReportsOffset() = runTest {
        val target = File(tempFolder.root, "audio.m4a")
        val session = FakeSession(
            audioFormat = AiAudioTrackFormat(
                mime = AI_AAC_MIME,
                sampleRateHz = 44100,
                channelCount = 2,
                durationUs = 900_000_000L,
                bitRate = 128_000,
            ),
            chunks = listOf(
                sample(1_000_000L, 1),
                sample(1_023_220L, 2),
                sample(1_046_440L, 3),
            ),
        )
        val sink = FakeSink(target)
        val progress = mutableListOf<AiAudioExtractionProgress>()
        val result = core(session, sink).extract(asset, target) { progress += it }

        assertEquals(44100, result.sampleRateHz)
        assertEquals(2, result.channelCount)
        assertEquals(900_000L, result.durationMs)
        assertEquals(1000L, result.audioOffsetMs)
        assertEquals(3L, result.sampleCount)
        assertEquals(9L, result.outputBytes)
        assertEquals(target.absolutePath, result.outputPath)
        assertEquals(listOf(0L, 23_220L, 46_440L), sink.writtenTimes)
        assertEquals(3, sink.writtenBytes.size)
        assertArrayEquals(byteArrayOf(1, 1, 1), sink.writtenBytes[0])
        assertTrue(sink.finished)
        assertTrue(sink.closed)
        assertTrue(session.closed)
        assertTrue(progress.isNotEmpty())
        assertTrue(progress.zipWithNext().all { (a, b) -> a.processedBytes <= b.processedBytes })
        assertEquals(9L, progress.last().processedBytes)
        assertEquals(14_400_001L, progress.last().totalBytes)
    }

    @Test
    fun monoAndPreservedGapDoNotDropSilenceOrSpliceSamples() = runTest {
        val target = File(tempFolder.root, "mono.m4a")
        val session = FakeSession(
            audioFormat = AiAudioTrackFormat(
                mime = AI_AAC_MIME,
                sampleRateHz = 44100,
                channelCount = 1,
                durationUs = 1_200_000L,
            ),
            chunks = listOf(
                sample(500_000L, 10),
                sample(523_220L, 11),
                sample(700_000L, 12),
            ),
        )
        val sink = FakeSink(target)
        val result = core(session, sink).extract(asset, target)
        assertEquals(1, result.channelCount)
        assertEquals(500L, result.audioOffsetMs)
        assertEquals(1200L, result.durationMs)
        assertEquals(3L, result.sampleCount)
        assertEquals(listOf(0L, 23_220L, 200_000L), sink.writtenTimes)
        assertEquals(9L, result.outputBytes)
    }

    @Test
    fun offsetIsRelativeToVideoStartAndDurationFallsBackToAacFrame() = runTest {
        val target = File(tempFolder.root, "fallback.m4a")
        val session = FakeSession(
            audioFormat = AiAudioTrackFormat(
                mime = AI_AAC_MIME,
                sampleRateHz = 44100,
                channelCount = 1,
                durationUs = null,
            ),
            sourceStartUs = 1_000_000L,
            chunks = listOf(sample(2_000_000L, 1), sample(2_023_220L, 2)),
        )
        val sink = FakeSink(target)
        val result = core(session, sink).extract(asset, target)
        assertEquals(1000L, result.audioOffsetMs)
        // last normalized 23220us + AAC frame 23219us = 46439us → 46ms
        assertEquals(46L, result.durationMs)
    }

    @Test
    fun codecConfigSampleIsSkippedWithoutShiftingTimeline() = runTest {
        val target = File(tempFolder.root, "config.m4a")
        val session = FakeSession(
            audioFormat = AiAudioTrackFormat(
                mime = AI_AAC_MIME,
                sampleRateHz = 48000,
                channelCount = 2,
                durationUs = 2_000_000L,
            ),
            chunks = listOf(
                AiAudioSampleChunk(0L, byteArrayOf(9, 9), isCodecConfig = true),
                sample(1_000_000L, 1),
                sample(1_021_333L, 2),
            ),
        )
        val sink = FakeSink(target)
        val result = core(session, sink).extract(asset, target)
        assertEquals(2L, result.sampleCount)
        assertEquals(1000L, result.audioOffsetMs)
        assertEquals(listOf(0L, 21_333L), sink.writtenTimes)
        assertEquals(2, sink.writtenBytes.size)
    }

    @Test
    fun rejectsNoAudioTrackWithoutOpeningSinkAndCleansTarget() = runTest {
        val target = File(tempFolder.root, "noaudio.m4a")
        val session = FakeSession(audioFormat = null, chunks = emptyList())
        var sinkOpened = 0
        val core = AacAudioTrackExtractorCore(
            openSession = { session },
            openSink = { sinkOpened++; FakeSink(target) },
            availableSpaceBytes = { Long.MAX_VALUE },
        )
        val error = failure { core.extract(asset, target) }
        assertEquals(AiAudioExtractionErrorCode.NoAudioTrack, error.code)
        assertEquals(0, sinkOpened)
        assertFalse(target.exists())
        assertTrue(session.closed)
    }

    @Test
    fun rejectsUnsupportedCodecAndInsufficientStorageBeforeSink() = runTest {
        val target = File(tempFolder.root, "unsupported.m4a")
        val mpeg = FakeSession(
            audioFormat = AiAudioTrackFormat("audio/mpeg", 44100, 2, durationUs = 1_000_000L),
            chunks = listOf(sample(0, 1)),
        )
        var sinkOpened = 0
        val core = AacAudioTrackExtractorCore(
            openSession = { mpeg },
            openSink = { sinkOpened++; FakeSink(target) },
            availableSpaceBytes = { Long.MAX_VALUE },
        )
        assertEquals(AiAudioExtractionErrorCode.UnsupportedAudioCodec, failure { core.extract(asset, target) }.code)
        assertEquals(0, sinkOpened)
        assertFalse(target.exists())

        val aac = FakeSession(
            audioFormat = AiAudioTrackFormat(
                AI_AAC_MIME,
                44100,
                2,
                durationUs = 900_000_000L,
                bitRate = 128_000,
            ),
            chunks = listOf(sample(0, 1)),
        )
        val noSpace = AacAudioTrackExtractorCore(
            openSession = { aac },
            openSink = { sinkOpened++; FakeSink(target) },
            availableSpaceBytes = { 0L },
        )
        assertEquals(AiAudioExtractionErrorCode.InsufficientStorage, failure { noSpace.extract(asset, target) }.code)
        assertEquals(0, sinkOpened)
    }

    @Test
    fun rejectsCorruptReadInvalidTimelineAndEmptyAudio() = runTest {
        val target = File(tempFolder.root, "corrupt.m4a")
        val corruptSession = FakeSession(
            audioFormat = aacFormat(),
            chunks = listOf(sample(0, 1)),
            readErrorAt = 1,
        )
        val corruptSink = FakeSink(target)
        val corruptCore = core(corruptSession, corruptSink)
        assertEquals(AiAudioExtractionErrorCode.CorruptSource, failure { corruptCore.extract(asset, target) }.code)
        assertFalse(target.exists())
        assertTrue(corruptSink.closed)
        assertTrue(corruptSession.closed)

        val badTimelineSession = FakeSession(
            audioFormat = aacFormat(durationUs = 1_000_000L),
            chunks = listOf(sample(100_000L, 1), sample(90_000L, 2)),
        )
        val badTimelineSink = FakeSink(target)
        assertEquals(
            AiAudioExtractionErrorCode.InvalidTimeline,
            failure { core(badTimelineSession, badTimelineSink).extract(asset, target) }.code,
        )
        assertFalse(target.exists())

        val emptySession = FakeSession(
            audioFormat = aacFormat(durationUs = 1_000_000L),
            chunks = listOf(AiAudioSampleChunk(0L, byteArrayOf(1), isCodecConfig = true)),
        )
        assertEquals(
            AiAudioExtractionErrorCode.EmptyAudio,
            failure { core(emptySession, FakeSink(target)).extract(asset, target) }.code,
        )
        assertFalse(target.exists())
    }

    @Test
    fun writeFailureAndCancellationCleanUpSinkSessionAndTarget() = runTest {
        val target = File(tempFolder.root, "cleanup.m4a")
        val writeSession = FakeSession(
            audioFormat = aacFormat(durationUs = 1_000_000L),
            chunks = listOf(sample(0, 1), sample(23_220L, 2)),
        )
        val writeSink = FakeSink(target, failWriteAt = 1)
        assertEquals(
            AiAudioExtractionErrorCode.IoFailure,
            failure { core(writeSession, writeSink).extract(asset, target) }.code,
        )
        assertFalse(target.exists())
        assertTrue(writeSink.closed)
        assertTrue(writeSession.closed)

        val cancelSession = FakeSession(
            audioFormat = aacFormat(durationUs = 1_000_000L),
            chunks = listOf(sample(0, 1), sample(23_220L, 2)),
        )
        val cancelSink = FakeSink(target)
        val cancelled = runCatching {
            core(cancelSession, cancelSink).extract(asset, target) {
                throw CancellationException("取消")
            }
        }.exceptionOrNull()
        assertTrue(cancelled is CancellationException)
        assertFalse(target.exists())
        assertTrue(cancelSink.closed)
        assertTrue(cancelSession.closed)
    }

    private fun core(session: AiAudioTrackSession, sink: AiAudioTrackSink): AacAudioTrackExtractorCore =
        AacAudioTrackExtractorCore(
            openSession = { session },
            openSink = { sink },
            availableSpaceBytes = { Long.MAX_VALUE },
        )

    private suspend fun failure(block: suspend () -> Unit): AiAudioExtractionException {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("expected AiAudioExtractionException but was $error", error is AiAudioExtractionException)
        return error as AiAudioExtractionException
    }

    private fun aacFormat(durationUs: Long? = 900_000_000L) = AiAudioTrackFormat(
        mime = AI_AAC_MIME,
        sampleRateHz = 44100,
        channelCount = 2,
        durationUs = durationUs,
        bitRate = 128_000,
    )

    private fun sample(timeUs: Long, value: Int) = AiAudioSampleChunk(
        timeUs = timeUs,
        data = byteArrayOf(value.toByte(), value.toByte(), value.toByte()),
    )

    private fun asset(durationUs: Long, sizeBytes: Long) = VideoAsset(
        id = "local_demo",
        fingerprint = "demo-fingerprint",
        access = VideoAssetAccess.File("/tmp/source.mp4"),
        metadata = VideoMetadata(
            displayName = "source.mp4",
            durationUs = durationUs,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = "video/avc",
            audioMime = "audio/mp4a-latm",
            hasAudio = true,
            sizeBytes = sizeBytes,
            hdr = false,
            seekable = true,
            modifiedMs = 1L,
        ),
    )

    private class FakeSession(
        override val audioFormat: AiAudioTrackFormat?,
        private val chunks: List<AiAudioSampleChunk>,
        override val sourceStartUs: Long = 0L,
        private val readErrorAt: Int? = null,
    ) : AiAudioTrackSession {
        var closed = false
        private var index = 0

        override fun readNextSample(): AiAudioSampleChunk? {
            if (readErrorAt != null && index == readErrorAt) throw IOException("读取失败")
            val chunk = chunks.getOrNull(index++) ?: return null
            return chunk
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeSink(
        private val file: File,
        private val failWriteAt: Int? = null,
    ) : AiAudioTrackSink {
        val writtenTimes = mutableListOf<Long>()
        val writtenBytes = mutableListOf<ByteArray>()
        var finished = false
        var closed = false
        private var stream: FileOutputStream? = null
        private var writes = 0

        override fun addAudioTrack(format: AiAudioTrackFormat): Int = 0

        override fun start() {
            file.parentFile?.mkdirs()
            stream = FileOutputStream(file)
        }

        override fun writeSample(trackIndex: Int, timeUs: Long, data: ByteArray) {
            if (failWriteAt != null && writes == failWriteAt) throw IOException("写入失败")
            writes++
            writtenTimes += timeUs
            writtenBytes += data.copyOf()
            stream?.write(data)
        }

        override fun finish() {
            finished = true
            stream?.close()
            stream = null
        }

        override fun close() {
            closed = true
            runCatching { stream?.close() }
            stream = null
        }
    }
}
