package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.data.replay.ReplaySegmentInspector
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayResumeRulesTest {
    private fun evidence(
        interruptedId: String? = "replay-1",
        resumable: Boolean = true,
        journalId: String? = "replay-1",
        journalLiveId: String? = "1",
        hasSource: Boolean = true,
        expectedLiveId: String? = "1",
        segmentsValid: Boolean = true,
        segmentCount: Int = 2,
        journalSegmentCount: Int = 4,
        failureReason: String? = null,
    ) = ReplayResumeEvidence(
        interruptedId = interruptedId,
        interruptedResumable = resumable,
        journalId = journalId,
        journalLiveId = journalLiveId,
        journalHasSource = hasSource,
        expectedLiveId = expectedLiveId,
        segmentsValid = segmentsValid,
        segmentCount = segmentCount,
        journalSegmentCount = journalSegmentCount,
        segmentFailureReason = failureReason,
    )

    @Test
    fun availableOnlyWhenStateJournalSourceAndSegmentsAllMatch() {
        val ok = ReplayResumeRules.evaluate("replay-1", evidence())
        assertTrue(ok.resumable)
        assertEquals(ReplayResumeStatus.Available, ok.status)

        fun reasonOf(evidence: ReplayResumeEvidence) =
            ReplayResumeRules.evaluate("replay-1", evidence)

        assertFalse(reasonOf(evidence(interruptedId = "replay-2")).resumable)
        assertFalse(reasonOf(evidence(resumable = false)).resumable)
        assertFalse(reasonOf(evidence(journalId = null)).resumable)
        assertFalse(reasonOf(evidence(hasSource = false)).resumable)
        assertEquals("source_mismatch", reasonOf(evidence(journalLiveId = "other")).reason)
        assertFalse(reasonOf(evidence(segmentsValid = false, segmentCount = 0)).resumable)
        assertEquals(
            "truncated_segment",
            reasonOf(evidence(segmentsValid = false, failureReason = "truncated_segment")).reason,
        )
        assertEquals("segment_count_mismatch", reasonOf(evidence(segmentCount = 5)).reason)
        // 相同回放任务 ID 固定，不同项目不会因同名标题接管下载。
        assertTrue(reasonOf(evidence(expectedLiveId = null)).resumable)
    }

    @Test
    fun segmentInspectorRejectsMissingEmptyTruncatedAndCorruptFragments() {
        val root = Files.createTempDirectory("replay-segments").toFile()
        try {
            assertEquals("no_segment_dir", ReplaySegmentInspector.inspect(File(root, "missing")).reason)

            val dir = File(root, "task").apply { mkdirs() }
            assertEquals("no_segments", ReplaySegmentInspector.inspect(dir).reason)

            val valid = ByteArray(188).also { it[0] = 0x47 }
            File(dir, "0.ts").writeBytes(valid)
            File(dir, "1.ts").writeBytes(valid + valid)
            val good = ReplaySegmentInspector.inspect(dir)
            assertTrue(good.valid)
            assertEquals(2, good.segmentCount)

            File(dir, "2.ts").writeBytes(ByteArray(0))
            assertEquals("empty_segment", ReplaySegmentInspector.inspect(dir).reason)
            File(dir, "2.ts").delete()

            File(dir, "2.ts").writeBytes(ByteArray(100).also { it[0] = 0x47 })
            assertEquals("truncated_segment", ReplaySegmentInspector.inspect(dir).reason)
            File(dir, "2.ts").delete()

            File(dir, "2.ts").writeBytes(ByteArray(188).also { it[0] = 0x00 })
            assertEquals("invalid_segment", ReplaySegmentInspector.inspect(dir).reason)
            File(dir, "2.ts").delete()

            // .part 是未完成残片，不替代完整 .ts；只要完整分片有效仍可续传。
            File(dir, "3.ts.part").writeBytes(ByteArray(10))
            assertTrue(ReplaySegmentInspector.inspect(dir).valid)
        } finally {
            root.deleteRecursively()
        }
    }
}
