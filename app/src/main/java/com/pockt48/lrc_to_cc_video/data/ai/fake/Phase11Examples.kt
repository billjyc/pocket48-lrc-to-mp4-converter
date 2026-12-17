package com.pockt48.lrc_to_cc_video.data.ai.fake

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJson
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload

/**
 * `docs/roadmap/muke-next/shared/phase11-examples.json` 的强类型入口。
 * 顶层键仅用于选择样例；HTTP 请求/响应只取对应键的值。
 */
internal data class Phase11Examples(
    val declare: AiAudioDeclare,
    val grant: AiUploadGrant,
    val verified: AiVerifiedUpload,
    val create: AiCreateJobRequest,
    val status: AiJobStatus,
    val result: AiAnalysisResult,
    val failure: AiErrorInfo,
    val capabilities: AiCapabilities,
    val reanalysis: AiReanalysisRequest,
    val statusV2: AiJobStatus,
    val resultV2: AiAnalysisResult,
) {
    companion object {
        private val REQUIRED_KEYS = setOf(
            "Declare",
            "Grant",
            "Verified",
            "Create",
            "Status",
            "Result",
            "Failure",
            "Capabilities",
            "Reanalysis",
            "StatusV2",
            "ResultV2",
        )

        fun parse(json: String): Phase11Examples {
            val root = AiJson.parseObject(json)
            for (key in REQUIRED_KEYS) {
                if (!root.has(key)) throw AiContractException("样例缺少顶层键 $key")
            }
            return Phase11Examples(
                declare = AiJsonCodec.decodeDeclare(AiJson.objectValue(root, "Declare").toString()),
                grant = AiJsonCodec.decodeGrant(AiJson.objectValue(root, "Grant").toString()),
                verified = AiJsonCodec.decodeVerified(AiJson.objectValue(root, "Verified").toString()),
                create = AiJsonCodec.decodeCreateJob(AiJson.objectValue(root, "Create").toString()),
                status = AiJsonCodec.decodeStatus(AiJson.objectValue(root, "Status").toString()),
                result = AiJsonCodec.decodeResult(AiJson.objectValue(root, "Result").toString()),
                failure = AiJsonCodec.decodeFailure(AiJson.objectValue(root, "Failure").toString()),
                capabilities = AiJsonCodec.decodeCapabilities(AiJson.objectValue(root, "Capabilities").toString()),
                reanalysis = AiJsonCodec.decodeReanalysis(AiJson.objectValue(root, "Reanalysis").toString()),
                statusV2 = AiJsonCodec.decodeStatus(AiJson.objectValue(root, "StatusV2").toString()),
                resultV2 = AiJsonCodec.decodeResult(AiJson.objectValue(root, "ResultV2").toString()),
            )
        }
    }
}
