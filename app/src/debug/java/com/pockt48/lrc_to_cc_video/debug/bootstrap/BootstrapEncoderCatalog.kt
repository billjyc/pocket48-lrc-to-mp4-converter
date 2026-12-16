package com.pockt48.lrc_to_cc_video.debug.bootstrap

import com.pockt48.lrc_to_cc_video.data.export.scanAvcSurfaceEncoders
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Bootstrap 候选编码器查询：复用生产声明能力查询（`AndroidDeclarationCapabilityQuery`）与
 * 既有 AVC Surface 编码器扫描，不依赖任何 VERIFIED 记录，也不修改生产编码器选择。
 */
internal data class BootstrapCandidateQueryResult(
    val declaration: CapabilityQueryResult,
    val candidates: List<EncoderIdentity>,
    val scanFailedCodecNames: List<String>,
    val scanEnumerationFailed: Boolean,
) {
    val declarationSummary: String
        get() = when (declaration) {
            is CapabilityQueryResult.Supported -> "Supported(encoders=[" +
                declaration.encoders.joinToString(", ") { "${it.codecName}:${it.hardwareAccelerated}" } + "])"
            CapabilityQueryResult.Unsupported -> "Unsupported"
            CapabilityQueryResult.QueryFailed -> "QueryFailed"
            CapabilityQueryResult.NotQueried -> "NotQueried"
        }
}

internal class BootstrapEncoderCatalog(
    private val declarationQuery: DeclarationCapabilityQuery,
) {
    suspend fun query(spec: OutputSpec): BootstrapCandidateQueryResult {
        val declaration = declarationQuery.query(spec)
        // 记录同口径的编码器扫描诊断，供证据复核；候选选择仍以声明能力查询为准。
        val scan = withContext(Dispatchers.IO) { scanAvcSurfaceEncoders() }
        val scanFailed = scan.failedCodecNames
        val candidates = when (declaration) {
            is CapabilityQueryResult.Supported -> declaration.encoders
            else -> emptyList()
        }
        return BootstrapCandidateQueryResult(
            declaration = declaration,
            candidates = candidates,
            scanFailedCodecNames = scanFailed,
            scanEnumerationFailed = scan.enumerationFailed,
        )
    }
}

/** 环境指纹中的编码器集合用于把捕获名映射回两字段身份；若环境不可用则退回候选列表。 */
internal fun bootstrapIdentityCandidates(
    candidates: List<EncoderIdentity>,
    environmentEncoders: List<EncoderIdentity>?,
): List<EncoderIdentity> = (environmentEncoders.orEmpty() + candidates).distinct()
