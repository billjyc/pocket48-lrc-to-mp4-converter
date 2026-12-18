package com.pockt48.lrc_to_cc_video.data.capability

import com.pockt48.lrc_to_cc_video.domain.cache.RegistryVersionSource
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRegistry
import com.pockt48.lrc_to_cc_video.domain.registry.RegistryBuildResult

/** 不可变 Registry 快照来源实现。 */
internal class ImmutableRegistryVersionSource(
    override val currentSnapshot: VerifiedOutputRegistry,
) : RegistryVersionSource

/**
 * 正式内置 Registry 数据源。
 * 仅包含经项目所有者人工审核批准的 VERIFIED 记录（经正式构建入口生成版本与哈希）。
 * 当前批准范围：vivo V2463A（iQOO Neo 10，Android API 37）720p@30，PureDanmu 与 Composition。
 * 证据来自 UX-03-03-B-05 最终构建 5677c01，见 docs/optimization/ux-03-03-b-05/candidate-registry-records.json。
 * 构建失败直接抛出，不使用空 Registry 或假版本掩盖错误；黄金测试向量不得写入正式 Registry。
 */
internal object BuiltinVerifiedRegistrySource {
    const val SCHEMA_VERSION = 1

    private const val V2463A_BUILD_FINGERPRINT =
        "vivo/PD2463/PD2463:17/CP2A.260605.016_V000L1/261119012143:user/release-keys"
    private const val V2463A_EVIDENCE_DIR = "docs/optimization/ux-03-03-b-05/evidence/perf"

    private val v2463aDevice = DeviceIdentity(manufacturer = "vivo", model = "V2463A", androidApi = 37)
    private val v2463aEncoder = EncoderIdentity("c2.qti.avc.encoder", hardwareAccelerated = true)
    private val v2463aEnvironment = DeviceEnvironmentFingerprint(
        buildFingerprint = V2463A_BUILD_FINGERPRINT,
        avcEncoders = listOf(
            EncoderIdentity("OMX.google.h264.encoder", hardwareAccelerated = false),
            EncoderIdentity("OMX.qcom.video.encoder.avc", hardwareAccelerated = true),
            EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false),
            EncoderIdentity("c2.qti.avc.encoder", hardwareAccelerated = true),
        ),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )

    internal val approvedRecords: List<VerifiedOutputRecord> = listOf(
        VerifiedOutputRecord(
            device = v2463aDevice,
            environment = v2463aEnvironment,
            encoder = v2463aEncoder,
            spec = OutputSpec(width = 1280, height = 720, fps = 30),
            mode = ExportMode.PureDanmu,
            evidenceRef = "$V2463A_EVIDENCE_DIR/final-iqoo-n2-720p-pure-B/result.json",
            verifiedAtUtc = "2026-12-16T15:00:22.605701Z",
        ),
        VerifiedOutputRecord(
            device = v2463aDevice,
            environment = v2463aEnvironment,
            encoder = v2463aEncoder,
            spec = OutputSpec(width = 1280, height = 720, fps = 30),
            mode = ExportMode.Composition,
            evidenceRef = "$V2463A_EVIDENCE_DIR/final-iqoo-n2-720p-comp-B/result.json",
            verifiedAtUtc = "2026-12-16T15:00:30.195926Z",
        ),
    )

    fun builtIn(): RegistryVersionSource = from(VerifiedOutputRegistry.build(SCHEMA_VERSION, approvedRecords))

    fun from(result: RegistryBuildResult): RegistryVersionSource = when (result) {
        is RegistryBuildResult.Success -> ImmutableRegistryVersionSource(result.registry)
        is RegistryBuildResult.Failure -> error("正式 Registry 构建失败，不发布快照: ${result.reason}")
    }
}
