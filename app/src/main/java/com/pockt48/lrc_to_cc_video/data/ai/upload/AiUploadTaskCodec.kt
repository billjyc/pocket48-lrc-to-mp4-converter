package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.contract.AiContractException
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJson
import com.pockt48.lrc_to_cc_video.data.ai.contract.AiJsonCodec
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import org.json.JSONArray
import org.json.JSONObject

/** 本地任务日志编解码：只持久化恢复所需信息，不保存 OSS URL/Headers 或访问令牌。 */
internal object AiUploadTaskCodec {
    private const val VERSION = 1

    fun encode(record: AiUploadTaskRecord): String {
        val obj = JSONObject()
            .put("task_version", VERSION)
            .put("task_id", record.taskId)
            .put("asset_id", record.assetId)
            .put("source_id", record.sourceId)
            .put("source_fingerprint", record.sourceFingerprint)
            .put("source_duration_ms", record.sourceDurationMs)
            .put("source_uri", record.sourceUri ?: JSONObject.NULL)
            .put("request", encodeRequest(record.request))
            .put("phase", record.phase.wireValue)
            .put("audio", record.audio?.let(::encodeAudio) ?: JSONObject.NULL)
            .put("upload_id", record.uploadId ?: JSONObject.NULL)
            .put("declare_attempt", record.declareAttempt)
            .put("upload_attempted", record.uploadAttempted)
            .put("verified", record.verified)
            .put("bind_until_ms", record.bindUntilMs ?: JSONObject.NULL)
            .put("create_attempted", record.createAttempted)
            .put("create_request_snapshot", record.createRequestSnapshot ?: JSONObject.NULL)
            .put("create_outcome_unknown", record.createOutcomeUnknown)
            .put("job_id", record.jobId ?: JSONObject.NULL)
            .put("error_code", record.errorCode ?: JSONObject.NULL)
            .put("error_message", record.errorMessage ?: JSONObject.NULL)
            .put("error_retryable", record.errorRetryable)
            .put("error_request_id", record.errorRequestId ?: JSONObject.NULL)
            .put("updated_at_ms", record.updatedAtMs)
        return obj.toString()
    }

    fun decode(json: String): AiUploadTaskRecord {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            required = setOf(
                "task_version",
                "task_id",
                "asset_id",
                "source_id",
                "source_fingerprint",
                "source_duration_ms",
                "source_uri",
                "request",
                "phase",
                "audio",
                "upload_id",
                "declare_attempt",
                "upload_attempted",
                "verified",
                "bind_until_ms",
                "job_id",
                "error_code",
                "error_message",
                "error_retryable",
                "error_request_id",
                "updated_at_ms",
            ),
            optional = setOf("create_attempted", "create_request_snapshot", "create_outcome_unknown"),
        )
        if (AiJson.int(obj, "task_version") != VERSION) {
            throw AiContractException("task_version 不受支持")
        }
        val taskId = AiJson.string(obj, "task_id")
        AiJson.requireLength(taskId, 1, 128, "task_id")
        val phaseWire = AiJson.string(obj, "phase")
        val phase = AiUploadTaskPhase.fromWire(phaseWire)
            ?: throw AiContractException("phase 非法：$phaseWire")
        val declareAttempt = AiJson.int(obj, "declare_attempt")
        AiJson.requireIntRange(declareAttempt, 1, null, "declare_attempt")
        val assetId = AiJson.string(obj, "asset_id").also { AiJson.requireLength(it, 1, 128, "asset_id") }
        return AiUploadTaskRecord(
            taskId = taskId,
            assetId = assetId,
            sourceId = AiJson.string(obj, "source_id").also { AiJson.requireLength(it, 1, 128, "source_id") },
            sourceFingerprint = AiJson.string(obj, "source_fingerprint")
                .also { AiJson.requireLength(it, 1, 128, "source_fingerprint") },
            sourceDurationMs = AiJson.long(obj, "source_duration_ms").also {
                AiJson.requireRange(it, 1, 18_000_000L, "source_duration_ms")
            },
            sourceUri = AiJson.nullableString(obj, "source_uri"),
            request = decodeRequest(AiJson.objectValue(obj, "request")).copy(assetId = assetId),
            phase = phase,
            audio = AiJson.nullableObject(obj, "audio")?.let(::decodeAudio),
            uploadId = AiJson.nullableString(obj, "upload_id")?.also {
                AiJson.requireLength(it, 1, 128, "upload_id")
            },
            declareAttempt = declareAttempt,
            uploadAttempted = AiJson.boolean(obj, "upload_attempted"),
            verified = AiJson.boolean(obj, "verified"),
            bindUntilMs = AiJson.nullableLong(obj, "bind_until_ms"),
            createAttempted = if (obj.has("create_attempted")) AiJson.boolean(obj, "create_attempted") else false,
            createRequestSnapshot = if (obj.has("create_request_snapshot")) {
                AiJson.nullableString(obj, "create_request_snapshot")
            } else {
                null
            },
            createOutcomeUnknown = if (obj.has("create_outcome_unknown")) {
                AiJson.boolean(obj, "create_outcome_unknown")
            } else {
                false
            },
            jobId = AiJson.nullableString(obj, "job_id")?.also {
                AiJson.requireLength(it, 1, 128, "job_id")
            },
            errorCode = AiJson.nullableString(obj, "error_code"),
            errorMessage = AiJson.nullableString(obj, "error_message"),
            errorRetryable = AiJson.boolean(obj, "error_retryable"),
            errorRequestId = AiJson.nullableString(obj, "error_request_id"),
            updatedAtMs = AiJson.long(obj, "updated_at_ms"),
        )
    }

    private fun encodeRequest(request: AiAudioUploadRequest): JSONObject =
        JSONObject()
            .put("danmaku", encodeDanmaku(request.danmaku))
            .put("options", encodeOptions(request.options))
            .apply { request.liveId?.let { put("live_id", it) } }

    private fun decodeRequest(obj: JSONObject): AiAudioUploadRequest {
        AiJson.checkKeys(
            obj,
            required = setOf("danmaku", "options"),
            optional = setOf("live_id"),
        )
        val liveId = if (obj.has("live_id") && !obj.isNull("live_id")) {
            AiJson.string(obj, "live_id").also {
                if (!com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupRules.isValidLiveId(it)) {
                    throw AiContractException("live_id 非法")
                }
            }
        } else {
            null
        }
        return AiAudioUploadRequest(
            assetId = "",
            danmaku = decodeDanmaku(AiJson.objectValue(obj, "danmaku")),
            options = decodeOptions(AiJson.objectValue(obj, "options")),
            liveId = liveId,
        )
    }

    private fun encodeOptions(options: AiCreateOptions): JSONObject =
        JSONObject().put("language", options.language).put("highlights", options.highlights)

    private fun decodeOptions(obj: JSONObject): AiCreateOptions {
        AiJson.checkKeys(obj, setOf("language", "highlights"))
        val language = AiJson.string(obj, "language")
        if (language != "zh") throw AiContractException("options.language 必须为 zh")
        return AiCreateOptions(language, AiJson.boolean(obj, "highlights"))
    }

    private fun encodeDanmaku(danmaku: AiDanmaku): JSONObject = when (danmaku) {
        is AiDanmaku.Inline -> JSONObject()
            .put("mode", "inline")
            .put("offset_ms", danmaku.offsetMs)
            .put("items", JSONArray().apply { danmaku.items.forEach { put(encodeItem(it)) } })

        AiDanmaku.None -> JSONObject().put("mode", "none")
        AiDanmaku.Reuse -> throw IllegalArgumentException("上传任务不支持 reuse 弹幕模式")
    }

    private fun decodeDanmaku(obj: JSONObject): AiDanmaku {
        val mode = AiJson.string(obj, "mode")
        return when (mode) {
            "none" -> {
                AiJson.checkKeys(obj, setOf("mode"))
                AiDanmaku.None
            }
            "inline" -> {
                AiJson.checkKeys(obj, setOf("mode", "offset_ms", "items"))
                val array = AiJson.array(obj, "items")
                val items = ArrayList<AiDanmakuItem>(array.length())
                for (index in 0 until array.length()) {
                    val item = array.opt(index)
                    if (item !is JSONObject) throw AiContractException("items[$index] 必须为对象")
                    AiJson.checkKeys(item, setOf("id", "time_ms", "nickname", "text"))
                    items += AiDanmakuItem(
                        id = AiJson.string(item, "id"),
                        timeMs = AiJson.long(item, "time_ms"),
                        nickname = AiJson.string(item, "nickname"),
                        text = AiJson.string(item, "text"),
                    )
                }
                AiDanmaku.Inline(AiJson.long(obj, "offset_ms"), items)
            }
            else -> throw AiContractException("danmaku.mode 非法：$mode")
        }
    }

    private fun encodeItem(item: AiDanmakuItem): JSONObject =
        JSONObject()
            .put("id", item.id)
            .put("time_ms", item.timeMs)
            .put("nickname", item.nickname)
            .put("text", item.text)

    private fun encodeAudio(audio: AiUploadTaskAudio): JSONObject =
        JSONObject()
            .put("declare", JSONObject(AiJsonCodec.encodeDeclare(audio.declare)))
            .put("audio_offset_ms", audio.audioOffsetMs)

    private fun decodeAudio(obj: JSONObject): AiUploadTaskAudio {
        AiJson.checkKeys(obj, setOf("declare", "audio_offset_ms"))
        val declare: AiAudioDeclare = AiJsonCodec.decodeDeclare(AiJson.objectValue(obj, "declare").toString())
        return AiUploadTaskAudio(
            declare = declare,
            audioOffsetMs = AiJson.long(obj, "audio_offset_ms").also {
                AiJson.requireRange(it, -18_000_000L, 18_000_000L, "audio_offset_ms")
            },
        )
    }
}
