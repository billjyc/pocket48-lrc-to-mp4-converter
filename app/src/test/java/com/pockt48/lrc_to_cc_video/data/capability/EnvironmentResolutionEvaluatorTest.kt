package com.pockt48.lrc_to_cc_video.data.capability

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import org.junit.Assert.assertEquals
import org.junit.Test

/** 环境完整性与 API 28 分支映射。 */
class EnvironmentResolutionEvaluatorTest {

    private val hardware = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val software = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

    @Test
    fun completeScanProducesReadyFingerprint() {
        val resolution = EnvironmentResolutionEvaluator.evaluate(
            EnvironmentScan(
                buildFingerprint = "fingerprint",
                encoders = listOf(software, hardware),
                media3Version = "1.11.1",
                pipelineVersion = 1,
            ),
        )

        assertEquals(
            EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint(
                    buildFingerprint = "fingerprint",
                    avcEncoders = listOf(hardware, software),
                    media3Version = "1.11.1",
                    pipelineVersion = 1,
                ),
            ),
            resolution,
        )
    }

    @Test
    fun incompleteScanProducesIncompleteRegardlessOfFields() {
        val resolution = EnvironmentResolutionEvaluator.evaluate(
            EnvironmentScan(
                buildFingerprint = "fingerprint",
                encoders = listOf(hardware),
                media3Version = "1.11.1",
                pipelineVersion = 1,
                incomplete = true,
            ),
        )

        assertEquals(EnvironmentResolution.Incomplete, resolution)
    }

    @Test
    fun api28IncompleteFlagPreventsReadyEnvironment() {
        val api = 28
        val hardwareKnown = AndroidApiCompatibility.canDetermineHardwareAcceleration(api)

        val resolution = EnvironmentResolutionEvaluator.evaluate(
            EnvironmentScan(
                buildFingerprint = "fingerprint",
                encoders = emptyList(),
                media3Version = "1.11.1",
                pipelineVersion = 1,
                incomplete = !hardwareKnown,
            ),
        )

        assertEquals(EnvironmentResolution.Incomplete, resolution)
    }

    @Test
    fun emptyEncodersOrMissingFingerprintProducesIncomplete() {
        assertEquals(
            EnvironmentResolution.Incomplete,
            EnvironmentResolutionEvaluator.evaluate(
                EnvironmentScan("fingerprint", emptyList(), "1.11.1", 1),
            ),
        )
        assertEquals(
            EnvironmentResolution.Incomplete,
            EnvironmentResolutionEvaluator.evaluate(
                EnvironmentScan(null, listOf(hardware), null, 1),
            ),
        )
        assertEquals(
            EnvironmentResolution.Incomplete,
            EnvironmentResolutionEvaluator.evaluate(
                EnvironmentScan("fingerprint", listOf(hardware), "1.11.1", 0),
            ),
        )
    }

    @Test
    fun fingerprintOfReturnsNullForNonReady() {
        assertEquals(null, EnvironmentResolutionEvaluator.fingerprintOf(EnvironmentResolution.Incomplete))
        assertEquals(null, EnvironmentResolutionEvaluator.fingerprintOf(EnvironmentResolution.Pending))
    }
}
