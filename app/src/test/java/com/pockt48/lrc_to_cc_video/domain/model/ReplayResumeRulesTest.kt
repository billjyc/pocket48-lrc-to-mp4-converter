package com.pockt48.lrc_to_cc_video.domain.model

import com.pockt48.lrc_to_cc_video.data.replay.ReplaySegmentIdentity
import com.pockt48.lrc_to_cc_video.data.replay.ReplaySegmentInspector
import com.pockt48.lrc_to_cc_video.data.replay.ReplaySegmentManifest
import com.pockt48.lrc_to_cc_video.data.replay.ReplaySegmentProof
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun testSegment(index: Int, url: String, mediaSequence: Long? = index.toLong()): ReplaySegment =
    ReplaySegment(
        index = index,
        url = url,
        durationMs = 1_000L,
        sourceFingerprint = requireNotNull(ReplaySegmentIdentity.fingerprint(url)),
        mediaSequence = mediaSequence,
    )

class ReplayResumeRulesTest {
    private fun evidence(
        interruptedId: String? = "replay-1",
        resumable: Boolean = true,
        journalId: String? = "replay-1",
        journalLiveId: String? = "1",
        hasSource: Boolean = true,
        expectedLiveId: String? = "1",
        structureValid: Boolean = true,
        integrityConfirmed: Boolean = true,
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
        segmentsStructureValid = structureValid,
        segmentsIntegrityConfirmed = integrityConfirmed,
        segmentCount = segmentCount,
        journalSegmentCount = journalSegmentCount,
        segmentFailureReason = failureReason,
    )

    @Test
    fun availableOnlyWhenStateJournalSourceAndIntegrityAllConfirmed() {
        val ok = ReplayResumeRules.evaluate("replay-1", evidence())
        assertTrue(ok.resumable)
        assertEquals(ReplayResumeStatus.Available, ok.status)

        fun check(evidence: ReplayResumeEvidence) = ReplayResumeRules.evaluate("replay-1", evidence)

        assertFalse(check(evidence(interruptedId = "replay-2")).resumable)
        assertFalse(check(evidence(resumable = false)).resumable)
        assertFalse(check(evidence(journalId = null)).resumable)
        assertFalse(check(evidence(hasSource = false)).resumable)
        assertEquals("source_mismatch", check(evidence(journalLiveId = "other")).reason)
        assertFalse(check(evidence(structureValid = false, segmentCount = 0)).resumable)
        assertEquals(
            "truncated_segment",
            check(evidence(structureValid = false, failureReason = "truncated_segment")).reason,
        )
        // 结构有效但缺少权威完整性证据或摘要不一致：保守要求重新解析，不展示继续下载。
        assertEquals(
            "integrity_unconfirmed",
            check(evidence(integrityConfirmed = false, failureReason = "integrity_unconfirmed")).reason,
        )
        assertEquals(
            "integrity_mismatch",
            check(evidence(integrityConfirmed = false, failureReason = "integrity_mismatch")).reason,
        )
        assertEquals("segment_count_mismatch", check(evidence(segmentCount = 5)).reason)
        // 相同回放任务 ID 固定，不同项目不会因同名标题接管下载。
        assertTrue(check(evidence(expectedLiveId = null)).resumable)
    }

    @Test
    fun segmentInspectorValidatesStructureEveryPacketIndexAndIntegrityEvidence() {
        val root = Files.createTempDirectory("replay-segments").toFile()
        try {
            assertEquals("no_segment_dir", ReplaySegmentInspector.inspect(File(root, "missing")).reason)

            val dir = File(root, "task").apply { mkdirs() }
            assertEquals("no_segments", ReplaySegmentInspector.inspect(dir).reason)

            val valid = ByteArray(188).also { it[0] = 0x47 }
            File(dir, "0.ts").writeBytes(valid)
            File(dir, "1.ts").writeBytes(valid + valid)

            // 没有权威清单：结构有效但完整性未确认。
            val unconfirmed = ReplaySegmentInspector.inspect(dir)
            assertTrue(unconfirmed.structureValid)
            assertFalse(unconfirmed.integrityConfirmed)
            assertEquals("integrity_unconfirmed", unconfirmed.reason)

            val segment0 = testSegment(0, "https://idol-vod.48.cn/vod/a/000.ts")
            val segment1 = testSegment(1, "https://idol-vod.48.cn/vod/a/001.ts")
            val proofs = mapOf(
                0 to requireNotNull(ReplaySegmentManifest.proofFor(File(dir, "0.ts"), segment0)),
                1 to requireNotNull(ReplaySegmentManifest.proofFor(File(dir, "1.ts"), segment1)),
            )
            val good = ReplaySegmentInspector.inspect(dir, expectedSegmentCount = 2, proofs = proofs)
            assertTrue(good.structureValid)
            assertTrue(good.integrityConfirmed)
            assertEquals(2, good.segmentCount)

            // 第二个 TS 包同步字节损坏（首字节仍合法）：结构校验必须失败。
            val corruptPacket = valid + valid
            corruptPacket[188] = 0x00
            File(dir, "1.ts").writeBytes(corruptPacket)
            assertEquals("invalid_segment", ReplaySegmentInspector.inspect(dir).reason)
            File(dir, "1.ts").writeBytes(valid + valid)

            // 完整包边界截断：长度仍为 188 整数倍但权威长度/摘要不匹配。
            File(dir, "1.ts").writeBytes(valid)
            val boundaryTruncated = ReplaySegmentInspector.inspect(dir, expectedSegmentCount = 2, proofs = proofs)
            assertTrue(boundaryTruncated.structureValid)
            assertFalse(boundaryTruncated.integrityConfirmed)
            assertEquals("integrity_mismatch", boundaryTruncated.reason)
            File(dir, "1.ts").writeBytes(valid + valid)

            // 非整包截断。
            File(dir, "2.ts").writeBytes(ByteArray(100).also { it[0] = 0x47 })
            assertEquals("truncated_segment", ReplaySegmentInspector.inspect(dir).reason)
            File(dir, "2.ts").delete()

            // 空文件。
            File(dir, "2.ts").writeBytes(ByteArray(0))
            assertEquals("empty_segment", ReplaySegmentInspector.inspect(dir).reason)
            File(dir, "2.ts").delete()

            // 非法索引文件名与越界索引。
            File(dir, "abc.ts").writeBytes(valid)
            assertEquals("invalid_segment_name", ReplaySegmentInspector.inspect(dir).reason)
            File(dir, "abc.ts").delete()
            File(dir, "01.ts").writeBytes(valid)
            assertEquals("invalid_segment_name", ReplaySegmentInspector.inspect(dir).reason)
            File(dir, "01.ts").delete()
            File(dir, "5.ts").writeBytes(valid)
            assertEquals("invalid_segment_index", ReplaySegmentInspector.inspect(dir, expectedSegmentCount = 2).reason)
            File(dir, "5.ts").delete()

            // 校验后分片内容发生变化（同长度）：完整性不匹配。
            val changed = valid + valid
            changed[375] = 0x01
            File(dir, "1.ts").writeBytes(changed)
            val changedInspection = ReplaySegmentInspector.inspect(dir, expectedSegmentCount = 2, proofs = proofs)
            assertTrue(changedInspection.structureValid)
            assertFalse(changedInspection.integrityConfirmed)
            assertEquals("integrity_mismatch", changedInspection.reason)
            File(dir, "1.ts").writeBytes(valid + valid)

            // .part 是未完成残片，不替代完整 .ts；完整分片证据仍有效。
            File(dir, "3.ts.part").writeBytes(ByteArray(10))
            assertTrue(ReplaySegmentInspector.inspect(dir, expectedSegmentCount = 2, proofs = proofs).integrityConfirmed)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun manifestRoundTripAndProofForFileAreStable() {
        val root = Files.createTempDirectory("replay-proof").toFile()
        try {
            val file = File(root, "0.ts").apply { writeBytes(ByteArray(376).also { it[0] = 0x47; it[188] = 0x47 }) }
            val segment = testSegment(0, "https://idol-vod.48.cn/vod/a/000.ts?token=abc")
            val proof = ReplaySegmentManifest.proofFor(file, segment)
            assertNotNull(proof)
            assertEquals(376L, proof!!.bytes)
            assertEquals(64, proof.sha256.length)
            assertEquals(segment.sourceFingerprint, proof.urlFingerprint)
            assertEquals(segment.mediaSequence, proof.mediaSequence)

            val encoded = ReplaySegmentManifest.encode(mapOf(0 to proof))
            val decoded = ReplaySegmentManifest.decode(encoded)
            assertEquals(mapOf(0 to proof), decoded)
            // 缺少可靠来源身份时不得伪造默认值生成证明。
            assertNull(ReplaySegmentManifest.proofFor(file, ReplaySegment(0, segment.url, 1_000L)))
            // 持久化内容不包含原始签名 URL/查询参数。
            assertFalse(encoded.contains("token=abc"))
            // 损坏/旧版空清单不能证明完整性。
            assertTrue(ReplaySegmentManifest.decode("").isEmpty())
            assertTrue(ReplaySegmentManifest.decode("not-json").isEmpty())
            // 历史 manifest 缺少 urlFingerprint：解码时丢弃，不视为可信证明。
            val legacy = """[{"index":0,"bytes":376,"sha256":"${"a".repeat(64)}"}]"""
            assertTrue(ReplaySegmentManifest.decode(legacy).isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }
}
