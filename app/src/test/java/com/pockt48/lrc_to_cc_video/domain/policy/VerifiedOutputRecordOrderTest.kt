package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import org.junit.Assert.assertEquals
import org.junit.Test

/** Ambiguous.candidates 与 Registry 记录的稳定排序（Rev.2.2 §4.6.6 / §4.7.1）。 */
class VerifiedOutputRecordOrderTest {

    private val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    private val hardwareEncoder = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val softwareEncoder = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)
    private val environment = DeviceEnvironmentFingerprint(
        buildFingerprint = "fingerprint",
        avcEncoders = listOf(hardwareEncoder, softwareEncoder),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )
    private val spec = OutputSpec(1280, 720, 30)

    private fun record(
        encoder: EncoderIdentity = hardwareEncoder,
        verifiedAtUtc: String = "2026-12-15T00:00:00Z",
        environmentFingerprint: DeviceEnvironmentFingerprint = environment,
        evidenceRef: String = "evidence-1",
        mode: ExportMode = ExportMode.Composition,
    ) = VerifiedOutputRecord(
        device = device,
        environment = environmentFingerprint,
        encoder = encoder,
        spec = spec,
        mode = mode,
        evidenceRef = evidenceRef,
        verifiedAtUtc = verifiedAtUtc,
    )

    @Test
    fun twoCandidatesWithDifferentEncodersSortIdenticallyRegardlessOfInputOrder() {
        val hardwareRecord = record(encoder = hardwareEncoder, evidenceRef = "evidence-a")
        val softwareRecord = record(encoder = softwareEncoder, evidenceRef = "evidence-b")

        val forward = VerifiedOutputRecordOrder.sortCandidates(listOf(hardwareRecord, softwareRecord))
        val reversed = VerifiedOutputRecordOrder.sortCandidates(listOf(softwareRecord, hardwareRecord))

        assertEquals(listOf(hardwareRecord, softwareRecord), forward)
        assertEquals(forward, reversed)
    }

    @Test
    fun threeOrMoreCandidatesProduceTheSameOrderForEveryInputPermutation() {
        val candidates = listOf(
            record(encoder = hardwareEncoder, verifiedAtUtc = "2026-12-15T00:00:00Z", evidenceRef = "e-3"),
            record(encoder = softwareEncoder, verifiedAtUtc = "2026-01-01T00:00:00Z", evidenceRef = "e-1"),
            record(encoder = hardwareEncoder, verifiedAtUtc = "2026-01-01T00:00:00Z", evidenceRef = "e-2"),
            record(encoder = softwareEncoder, verifiedAtUtc = "2026-12-15T00:00:00Z", evidenceRef = "e-4"),
        )
        val expected = VerifiedOutputRecordOrder.sortCandidates(candidates)
        val permutations = candidates.permutations()

        assertEquals(24, permutations.size)
        for (permutation in permutations) {
            assertEquals(expected, VerifiedOutputRecordOrder.sortCandidates(permutation))
        }
        assertEquals(candidates.size, expected.size)
        assertEquals(candidates.toSet(), expected.toSet())
    }

    @Test
    fun encoderCodecNameAndHardwareFlagAreComparedInOrder() {
        val hardwareFalse = record(
            encoder = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false),
            evidenceRef = "a",
        )
        val hardwareTrue = record(
            encoder = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = true),
            evidenceRef = "b",
        )
        val otherCodec = record(encoder = hardwareEncoder, evidenceRef = "c")

        val sorted = VerifiedOutputRecordOrder.sortCandidates(listOf(otherCodec, hardwareTrue, hardwareFalse))

        assertEquals(listOf(otherCodec, hardwareFalse, hardwareTrue), sorted)
    }

    @Test
    fun verifiedAtUtcIsUsedAfterEncoderIdentity() {
        val earlier = record(encoder = softwareEncoder, verifiedAtUtc = "2026-01-01T00:00:00Z", evidenceRef = "z")
        val later = record(encoder = softwareEncoder, verifiedAtUtc = "2026-12-15T00:00:00Z", evidenceRef = "a")

        assertEquals(
            listOf(earlier, later),
            VerifiedOutputRecordOrder.sortCandidates(listOf(later, earlier)),
        )
    }

    @Test
    fun environmentTieBreakersCompareBuildEncodersMedia3AndPipeline() {
        val base = environment
        val nullBuild = base.copy(buildFingerprint = null)
        val aBuild = base.copy(buildFingerprint = "a")
        val bBuild = base.copy(buildFingerprint = "b")
        val noEncoders = base.copy(avcEncoders = emptyList())
        val nullMedia3 = base.copy(media3Version = null)
        val pipelineTwo = base.copy(pipelineVersion = 2)

        val records = listOf(
            record(environmentFingerprint = pipelineTwo, evidenceRef = "p2"),
            record(environmentFingerprint = nullMedia3, evidenceRef = "null-media3"),
            record(environmentFingerprint = bBuild, evidenceRef = "b"),
            record(environmentFingerprint = noEncoders, evidenceRef = "no-encoders"),
            record(environmentFingerprint = aBuild, evidenceRef = "a"),
            record(environmentFingerprint = nullBuild, evidenceRef = "null-build"),
        )

        val sorted = VerifiedOutputRecordOrder.sortCandidates(records)

        // buildFingerprint(null < a < b) → avcEncoders(空列表更短) → media3Version(null < "1.11.1") → pipelineVersion
        assertEquals(
            listOf("null-build", "a", "b", "no-encoders", "null-media3", "p2"),
            sorted.map { it.evidenceRef },
        )
    }

    @Test
    fun avcEncodersCompareElementwiseAfterNormalization() {
        val first = record(
            environmentFingerprint = environment.copy(avcEncoders = listOf(softwareEncoder, hardwareEncoder)),
            evidenceRef = "first",
        )
        val second = record(
            environmentFingerprint = environment.copy(avcEncoders = listOf(hardwareEncoder)),
            evidenceRef = "second",
        )

        // 规范化排序后 [hardwareEncoder] 是 [hardwareEncoder, softwareEncoder] 的前缀，短列表在前。
        assertEquals(
            listOf(second, first),
            VerifiedOutputRecordOrder.sortCandidates(listOf(first, second)),
        )
    }

    @Test
    fun evidenceRefBreaksFullTies() {
        val first = record(evidenceRef = "a")
        val second = record(evidenceRef = "b")

        assertEquals(
            listOf(first, second),
            VerifiedOutputRecordOrder.sortCandidates(listOf(second, first)),
        )
    }

    private fun <T> List<T>.permutations(): List<List<T>> =
        if (size <= 1) {
            listOf(this)
        } else {
            flatMapIndexed { index, item ->
                filterIndexed { otherIndex, _ -> otherIndex != index }
                    .permutations()
                    .map { listOf(item) + it }
            }
        }
}
