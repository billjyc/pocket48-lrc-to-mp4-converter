package com.pockt48.lrc_to_cc_video.domain.policy

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import org.junit.Assert.assertEquals
import org.junit.Test

/** 环境采集映射：规范化编码器 → Ready 指纹；同名不同硬件属性冲突 → Incomplete（§6.2）。 */
class DeviceEnvironmentResolutionMapperTest {

    private val hardware = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val software = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)

    @Test
    fun normalizedEncodersProduceAReadyFingerprintRegardlessOfInputOrder() {
        val forward = DeviceEnvironmentResolutionMapper.resolve("fingerprint", listOf(software, hardware), "1.11.1", 1)
        val reversed = DeviceEnvironmentResolutionMapper.resolve("fingerprint", listOf(hardware, software), "1.11.1", 1)

        assertEquals(forward, reversed)
        assertEquals(
            EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint(
                    buildFingerprint = "fingerprint",
                    avcEncoders = listOf(hardware, software),
                    media3Version = "1.11.1",
                    pipelineVersion = 1,
                ),
            ),
            forward,
        )
    }

    @Test
    fun sameCodecNameWithDifferentHardwareFlagProducesEnvironmentIncomplete() {
        val result = DeviceEnvironmentResolutionMapper.resolve(
            buildFingerprint = "fingerprint",
            rawEncoders = listOf(
                EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true),
                EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = false),
            ),
            media3Version = "1.11.1",
            pipelineVersion = 1,
        )

        assertEquals(EnvironmentResolution.Incomplete, result)
    }

    @Test
    fun emptyEncoderListProducesEnvironmentIncomplete() {
        assertEquals(
            EnvironmentResolution.Incomplete,
            DeviceEnvironmentResolutionMapper.resolve("fingerprint", emptyList(), "1.11.1", 1),
        )
    }

    @Test
    fun nonPositivePipelineVersionProducesEnvironmentIncomplete() {
        for (pipelineVersion in listOf(0, -1)) {
            assertEquals(
                EnvironmentResolution.Incomplete,
                DeviceEnvironmentResolutionMapper.resolve("fingerprint", listOf(hardware), "1.11.1", pipelineVersion),
            )
        }
    }

    @Test
    fun missingBuildFingerprintAndMedia3VersionProducesEnvironmentIncomplete() {
        assertEquals(
            EnvironmentResolution.Incomplete,
            DeviceEnvironmentResolutionMapper.resolve(null, listOf(hardware), null, 1),
        )
    }

    @Test
    fun buildFingerprintOrMedia3VersionAloneSatisfiesEnvironmentCompleteness() {
        val onlyBuild = DeviceEnvironmentResolutionMapper.resolve("fingerprint", listOf(hardware), null, 1)
        val onlyMedia3 = DeviceEnvironmentResolutionMapper.resolve(null, listOf(hardware), "1.11.1", 1)

        assertEquals(
            EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint("fingerprint", listOf(hardware), null, 1),
            ),
            onlyBuild,
        )
        assertEquals(
            EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint(null, listOf(hardware), "1.11.1", 1),
            ),
            onlyMedia3,
        )
    }
}
