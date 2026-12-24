package com.pockt48.lrc_to_cc_video.data.ai.contract

import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccessToken
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioProfile
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlight
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationKind
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiOperationState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiPreferences
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiProvenance
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSource
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummary
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSummaryChapter
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import com.pockt48.lrc_to_cc_video.domain.ai.model.StoredAiCredentials
import com.pockt48.lrc_to_cc_video.domain.ai.model.normalizeAiAccount
import org.json.JSONArray
import org.json.JSONObject

/**
 * mobile-v1 OpenAPI（1.0.0-rc.3）与 phase11-examples.json 的严格编解码。
 * 请求严格按字段和类型序列化；响应严格拒绝缺字段、未知字段、类型不符与非法常量/枚举。
 */
internal object AiJsonCodec {
    private const val MAX_DURATION_MS = 18_000_000L
    private const val MAX_OFFSET_MS = 18_000_000L
    private const val MAX_DECLARE_BYTES = 268_435_456L
    private const val MAX_INLINE_ITEMS = 2000
    private const val MAX_EVIDENCE_IDS = 20
    private const val MAX_CHAPTERS = 100
    private const val MAX_PREFERENCES = 6
    private const val SUPPORTED_SCHEMA_VERSION = 1
    private const val SNAPSHOT_SCHEMA_VERSION = 1

    fun isValidIdempotencyKey(key: String): Boolean =
        key.length in 1..128 && key.all { it in '!'..'~' }

    // ---- Login / Token ----

    fun encodeLogin(request: AiLoginRequest): String {
        validateLogin(request)
        return JSONObject()
            .put("username", request.username)
            .put("password", request.password)
            .toString()
    }

    fun decodeLogin(json: String): AiLoginRequest {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(obj, setOf("username", "password"))
        val request = AiLoginRequest(
            username = AiJson.string(obj, "username"),
            password = AiJson.string(obj, "password"),
        )
        validateLogin(request)
        return request
    }

    private fun validateLogin(request: AiLoginRequest) {
        AiJson.requireLength(request.username, 1, 128, "username")
        AiJson.requireLength(request.password, 1, 512, "password")
    }

    fun decodeToken(json: String): AiAccessToken {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(obj, setOf("access_token", "token_type", "expires_at_ms"))
        val token = AiJson.string(obj, "access_token")
        val type = AiJson.string(obj, "token_type")
        if (type != "Bearer") throw AiContractException("token_type 必须为 Bearer")
        return AiAccessToken(
            accessToken = token,
            tokenType = type,
            expiresAtMs = AiJson.long(obj, "expires_at_ms"),
        )
    }

    // ---- Capabilities ----

    fun decodeCapabilities(json: String): AiCapabilities {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            setOf(
                "schema_version",
                "upload_enabled",
                "analysis_enabled",
                "highlights_enabled",
                "profiles",
                "features",
                "max_json_bytes",
                "max_inline_items",
            ),
        )
        requireSchemaVersion(AiJson.int(obj, "schema_version"))
        val profilesArray = AiJson.array(obj, "profiles")
        val profiles = ArrayList<AiAudioProfile>(profilesArray.length())
        for (index in 0 until profilesArray.length()) {
            val profile = profilesArray.opt(index)
            if (profile !is JSONObject) throw AiContractException("profiles[$index] 必须为对象")
            profiles += decodeProfile(profile)
        }
        return AiCapabilities(
            schemaVersion = SUPPORTED_SCHEMA_VERSION,
            uploadEnabled = AiJson.boolean(obj, "upload_enabled"),
            analysisEnabled = AiJson.boolean(obj, "analysis_enabled"),
            highlightsEnabled = AiJson.boolean(obj, "highlights_enabled"),
            profiles = profiles,
            features = AiJson.stringList(AiJson.array(obj, "features"), "features"),
            maxJsonBytes = AiJson.long(obj, "max_json_bytes"),
            maxInlineItems = AiJson.int(obj, "max_inline_items"),
        )
    }

    private fun decodeProfile(obj: JSONObject): AiAudioProfile {
        AiJson.checkKeys(
            obj,
            setOf("format", "mime", "codec", "sample_rates_hz", "channels", "max_bytes", "max_duration_ms"),
        )
        requireAudioConstants(
            format = AiJson.string(obj, "format"),
            mime = AiJson.string(obj, "mime"),
            codec = AiJson.string(obj, "codec"),
        )
        val rates = AiJson.array(obj, "sample_rates_hz")
        val sampleRates = ArrayList<Int>(rates.length())
        for (index in 0 until rates.length()) {
            sampleRates += intValue(rates.opt(index), "sample_rates_hz[$index]")
        }
        val channelsArray = AiJson.array(obj, "channels")
        val channels = ArrayList<Int>(channelsArray.length())
        for (index in 0 until channelsArray.length()) {
            channels += intValue(channelsArray.opt(index), "channels[$index]")
        }
        return AiAudioProfile(
            format = "m4a",
            mime = "audio/mp4",
            codec = "aac",
            sampleRatesHz = sampleRates,
            channels = channels,
            maxBytes = AiJson.long(obj, "max_bytes"),
            maxDurationMs = AiJson.long(obj, "max_duration_ms").also {
                AiJson.requireRange(it, 1, MAX_DURATION_MS, "max_duration_ms")
            },
        )
    }

    // ---- Declare / Grant / Verified ----

    fun encodeDeclare(declare: AiAudioDeclare): String {
        validateDeclare(declare)
        return JSONObject()
            .put("format", declare.format)
            .put("mime", declare.mime)
            .put("codec", declare.codec)
            .put("sample_rate_hz", declare.sampleRateHz)
            .put("channels", declare.channels)
            .put("size_bytes", declare.sizeBytes)
            .put("duration_ms", declare.durationMs)
            .put("audio_sha256", declare.audioSha256)
            .put("content_md5", declare.contentMd5)
            .toString()
    }

    fun decodeDeclare(json: String): AiAudioDeclare {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            setOf(
                "format",
                "mime",
                "codec",
                "sample_rate_hz",
                "channels",
                "size_bytes",
                "duration_ms",
                "audio_sha256",
                "content_md5",
            ),
        )
        val declare = AiAudioDeclare(
            format = AiJson.string(obj, "format"),
            mime = AiJson.string(obj, "mime"),
            codec = AiJson.string(obj, "codec"),
            sampleRateHz = AiJson.int(obj, "sample_rate_hz"),
            channels = AiJson.int(obj, "channels"),
            sizeBytes = AiJson.long(obj, "size_bytes"),
            durationMs = AiJson.long(obj, "duration_ms"),
            audioSha256 = AiJson.string(obj, "audio_sha256"),
            contentMd5 = AiJson.string(obj, "content_md5"),
        )
        validateDeclare(declare)
        return declare
    }

    private fun validateDeclare(declare: AiAudioDeclare) {
        requireAudioConstants(declare.format, declare.mime, declare.codec)
        AiJson.requireIntRange(declare.sampleRateHz, 1, null, "sample_rate_hz")
        AiJson.requireIntRange(declare.channels, 1, null, "channels")
        AiJson.requireRange(declare.sizeBytes, 1, MAX_DECLARE_BYTES, "size_bytes")
        AiJson.requireRange(declare.durationMs, 1, MAX_DURATION_MS, "duration_ms")
        AiJson.requireSha256(declare.audioSha256, "audio_sha256")
        AiJson.requireContentMd5(declare.contentMd5, "content_md5")
    }

    fun decodeGrant(json: String): AiUploadGrant {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            setOf("upload_id", "object_key", "method", "url", "headers", "size_bytes", "expires_at_ms"),
        )
        val method = AiJson.string(obj, "method")
        if (method != "PUT") throw AiContractException("method 必须为 PUT")
        val url = AiJson.string(obj, "url")
        AiJson.requireHttps(url, "url")
        val uploadId = AiJson.string(obj, "upload_id")
        AiJson.requireLength(uploadId, 1, 128, "upload_id")
        return AiUploadGrant(
            uploadId = uploadId,
            objectKey = AiJson.string(obj, "object_key"),
            method = method,
            url = url,
            headers = AiJson.stringMap(obj, "headers"),
            sizeBytes = AiJson.long(obj, "size_bytes"),
            expiresAtMs = AiJson.long(obj, "expires_at_ms"),
        )
    }

    fun decodeVerified(json: String): AiVerifiedUpload {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(obj, setOf("upload_id", "status", "size_bytes", "checksum_scope", "bind_until_ms"))
        val uploadId = AiJson.string(obj, "upload_id")
        AiJson.requireLength(uploadId, 1, 128, "upload_id")
        val status = AiJson.string(obj, "status")
        if (status != "verified") throw AiContractException("status 必须为 verified")
        val scope = AiJson.string(obj, "checksum_scope")
        if (scope != "oss_content_md5") throw AiContractException("checksum_scope 必须为 oss_content_md5")
        return AiVerifiedUpload(
            uploadId = uploadId,
            status = status,
            sizeBytes = AiJson.long(obj, "size_bytes"),
            checksumScope = scope,
            bindUntilMs = AiJson.nullableLong(obj, "bind_until_ms"),
        )
    }

    // ---- Create / Reanalysis ----

    fun encodeCreateJob(request: AiCreateJobRequest): String {
        validateCreateJob(request)
        return JSONObject()
            .put("schema_version", request.schemaVersion)
            .put("upload_id", request.uploadId)
            .put("source", encodeSource(request.source))
            .put("audio", encodeAudio(request.audio))
            .put("danmaku", encodeDanmaku(request.danmaku))
            .put("options", encodeOptions(request.options))
            .toString()
    }

    fun decodeCreateJob(json: String): AiCreateJobRequest {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(obj, setOf("schema_version", "upload_id", "source", "audio", "danmaku", "options"))
        val request = AiCreateJobRequest(
            schemaVersion = AiJson.int(obj, "schema_version"),
            uploadId = AiJson.string(obj, "upload_id"),
            source = decodeSource(AiJson.objectValue(obj, "source")),
            audio = decodeAudio(AiJson.objectValue(obj, "audio")),
            danmaku = decodeDanmaku(AiJson.objectValue(obj, "danmaku"), allowReuse = false),
            options = decodeOptions(AiJson.objectValue(obj, "options")),
        )
        validateCreateJob(request)
        return request
    }

    private fun validateCreateJob(request: AiCreateJobRequest) {
        requireSchemaVersion(request.schemaVersion)
        AiJson.requireLength(request.uploadId, 1, 128, "upload_id")
        validateSource(request.source)
        validateAudio(request.audio)
        if (request.danmaku is AiDanmaku.Reuse) throw AiContractException("Create 不支持 reuse 弹幕模式")
        validateDanmaku(request.danmaku)
        validateOptions(request.options)
    }

    fun encodeReanalysis(request: AiReanalysisRequest): String {
        validateReanalysis(request)
        return JSONObject()
            .put("base_result_version", request.baseResultVersion)
            .put("preferences", encodePreferences(request.preferences))
            .put("danmaku", encodeDanmaku(request.danmaku))
            .put("allow_paid_scan", request.allowPaidScan)
            .toString()
    }

    fun decodeReanalysis(json: String): AiReanalysisRequest {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            required = setOf("base_result_version", "preferences", "danmaku"),
            optional = setOf("allow_paid_scan"),
        )
        val request = AiReanalysisRequest(
            baseResultVersion = AiJson.long(obj, "base_result_version"),
            preferences = decodePreferences(AiJson.objectValue(obj, "preferences")),
            danmaku = decodeDanmaku(AiJson.objectValue(obj, "danmaku"), allowReuse = true),
            allowPaidScan = if (obj.has("allow_paid_scan")) AiJson.boolean(obj, "allow_paid_scan") else false,
        )
        validateReanalysis(request)
        return request
    }

    private fun validateReanalysis(request: AiReanalysisRequest) {
        AiJson.requireRange(request.baseResultVersion, 1, Long.MAX_VALUE, "base_result_version")
        validatePreferences(request.preferences)
        validateDanmaku(request.danmaku)
    }

    private fun encodePreferences(preferences: AiPreferences): JSONObject =
        JSONObject()
            .put("review_budget", preferences.reviewBudget.wireValue)
            .put("prefer", JSONArray().apply { preferences.prefer.forEach { put(it.wireValue) } })
            .put("avoid", JSONArray().apply { preferences.avoid.forEach { put(it.wireValue) } })

    private fun decodePreferences(obj: JSONObject): AiPreferences {
        AiJson.checkKeys(obj, required = emptySet(), optional = setOf("review_budget", "prefer", "avoid"))
        val budget = if (obj.has("review_budget")) {
            val wire = AiJson.string(obj, "review_budget")
            AiReviewBudget.fromWire(wire) ?: throw AiContractException("review_budget 非法：$wire")
        } else {
            AiReviewBudget.Standard
        }
        val prefer = if (obj.has("prefer")) decodeCategories(AiJson.array(obj, "prefer"), "prefer") else emptyList()
        val avoid = if (obj.has("avoid")) decodeCategories(AiJson.array(obj, "avoid"), "avoid") else emptyList()
        return AiPreferences(budget, prefer, avoid)
    }

    private fun decodeCategories(array: JSONArray, name: String): List<AiHighlightCategory> {
        AiJson.requireMaxItems(array.length(), MAX_PREFERENCES, name)
        val result = ArrayList<AiHighlightCategory>(array.length())
        for (index in 0 until array.length()) {
            val item = array.opt(index)
            if (item !is String) throw AiContractException("$name[$index] 必须为字符串")
            result += AiHighlightCategory.fromWire(item) ?: throw AiContractException("$name 类别非法：$item")
        }
        return result
    }

    private fun validatePreferences(preferences: AiPreferences) {
        AiJson.requireMaxItems(preferences.prefer.size, MAX_PREFERENCES, "prefer")
        AiJson.requireMaxItems(preferences.avoid.size, MAX_PREFERENCES, "avoid")
        val combined = preferences.prefer + preferences.avoid
        if (combined.size != combined.toSet().size) throw AiContractException("prefer/avoid 类别必须去重且互斥")
    }

    private fun encodeSource(source: AiSource): JSONObject =
        JSONObject()
            .put("source_id", source.sourceId)
            .put("source_fingerprint", source.sourceFingerprint)
            .put("duration_ms", source.durationMs)
            .apply { source.liveId?.let { put("live_id", it) } }

    private fun decodeSource(obj: JSONObject): AiSource {
        AiJson.checkKeys(
            obj,
            required = setOf("source_id", "source_fingerprint", "duration_ms"),
            optional = setOf("live_id"),
        )
        return AiSource(
            sourceId = AiJson.string(obj, "source_id"),
            sourceFingerprint = AiJson.string(obj, "source_fingerprint"),
            durationMs = AiJson.long(obj, "duration_ms"),
            liveId = if (obj.has("live_id") && !obj.isNull("live_id")) AiJson.string(obj, "live_id") else null,
        )
    }

    private fun validateSource(source: AiSource) {
        AiJson.requireLength(source.sourceId, 1, 128, "source_id")
        AiJson.requireLength(source.sourceFingerprint, 1, 128, "source_fingerprint")
        AiJson.requireRange(source.durationMs, 1, MAX_DURATION_MS, "source.duration_ms")
        source.liveId?.let {
            if (!AiLiveLookupRules.isValidLiveId(it)) throw AiContractException("source.live_id 非法")
        }
    }

    private fun encodeAudio(audio: AiAudio): JSONObject =
        JSONObject()
            .put("audio_sha256", audio.audioSha256)
            .put("duration_ms", audio.durationMs)
            .put("audio_offset_ms", audio.audioOffsetMs)
            .put("format", audio.format)

    private fun decodeAudio(obj: JSONObject): AiAudio {
        AiJson.checkKeys(obj, setOf("audio_sha256", "duration_ms", "audio_offset_ms", "format"))
        return AiAudio(
            audioSha256 = AiJson.string(obj, "audio_sha256"),
            durationMs = AiJson.long(obj, "duration_ms"),
            audioOffsetMs = AiJson.long(obj, "audio_offset_ms"),
            format = AiJson.string(obj, "format"),
        )
    }

    private fun validateAudio(audio: AiAudio) {
        AiJson.requireSha256(audio.audioSha256, "audio.audio_sha256")
        AiJson.requireRange(audio.durationMs, 1, MAX_DURATION_MS, "audio.duration_ms")
        AiJson.requireRange(audio.audioOffsetMs, -MAX_OFFSET_MS, MAX_OFFSET_MS, "audio.audio_offset_ms")
        if (audio.format != "m4a") throw AiContractException("audio.format 必须为 m4a")
    }

    private fun encodeOptions(options: AiCreateOptions): JSONObject =
        JSONObject()
            .put("language", options.language)
            .put("highlights", options.highlights)

    private fun decodeOptions(obj: JSONObject): AiCreateOptions {
        AiJson.checkKeys(obj, setOf("language", "highlights"))
        return AiCreateOptions(
            language = AiJson.string(obj, "language"),
            highlights = AiJson.boolean(obj, "highlights"),
        )
    }

    private fun validateOptions(options: AiCreateOptions) {
        if (options.language != "zh") throw AiContractException("options.language 必须为 zh")
    }

    private fun encodeDanmaku(danmaku: AiDanmaku): JSONObject = when (danmaku) {
        is AiDanmaku.Inline -> JSONObject()
            .put("mode", danmaku.mode)
            .put("offset_ms", danmaku.offsetMs)
            .put("items", JSONArray().apply { danmaku.items.forEach { put(encodeItem(it)) } })

        AiDanmaku.None -> JSONObject().put("mode", danmaku.mode)
        AiDanmaku.Reuse -> JSONObject().put("mode", danmaku.mode)
    }

    private fun encodeItem(item: AiDanmakuItem): JSONObject =
        JSONObject()
            .put("id", item.id)
            .put("time_ms", item.timeMs)
            .put("nickname", item.nickname)
            .put("text", item.text)

    private fun decodeDanmaku(obj: JSONObject, allowReuse: Boolean): AiDanmaku {
        if (!obj.has("mode")) throw AiContractException("缺少字段 mode")
        val mode = AiJson.string(obj, "mode")
        return when (mode) {
            "inline" -> {
                AiJson.checkKeys(obj, setOf("mode", "offset_ms", "items"))
                val itemsArray = AiJson.array(obj, "items")
                AiJson.requireMaxItems(itemsArray.length(), MAX_INLINE_ITEMS, "items")
                val items = ArrayList<AiDanmakuItem>(itemsArray.length())
                for (index in 0 until itemsArray.length()) {
                    val item = itemsArray.opt(index)
                    if (item !is JSONObject) throw AiContractException("items[$index] 必须为对象")
                    items += decodeItem(item, index)
                }
                AiDanmaku.Inline(
                    offsetMs = AiJson.long(obj, "offset_ms"),
                    items = items,
                )
            }
            "none" -> {
                AiJson.checkKeys(obj, setOf("mode"))
                AiDanmaku.None
            }
            "reuse" -> {
                if (!allowReuse) throw AiContractException("Create 不支持 reuse 弹幕模式")
                AiJson.checkKeys(obj, setOf("mode"))
                AiDanmaku.Reuse
            }
            else -> throw AiContractException("danmaku.mode 非法：$mode")
        }
    }

    private fun decodeItem(obj: JSONObject, index: Int): AiDanmakuItem {
        AiJson.checkKeys(obj, setOf("id", "time_ms", "nickname", "text"))
        val item = AiDanmakuItem(
            id = AiJson.string(obj, "id"),
            timeMs = AiJson.long(obj, "time_ms"),
            nickname = AiJson.string(obj, "nickname"),
            text = AiJson.string(obj, "text"),
        )
        AiJson.requireLength(item.id, 1, 128, "items[$index].id")
        AiJson.requireRange(item.timeMs, 0, null, "items[$index].time_ms")
        AiJson.requireLength(item.nickname, 0, 64, "items[$index].nickname")
        AiJson.requireLength(item.text, 1, 512, "items[$index].text")
        return item
    }

    private fun validateDanmaku(danmaku: AiDanmaku) {
        if (danmaku !is AiDanmaku.Inline) return
        AiJson.requireRange(danmaku.offsetMs, -MAX_OFFSET_MS, MAX_OFFSET_MS, "danmaku.offset_ms")
        AiJson.requireMaxItems(danmaku.items.size, MAX_INLINE_ITEMS, "danmaku.items")
        AiJson.requireUniqueIds(danmaku.items.map { it.id }, "danmaku.items")
        danmaku.items.forEachIndexed { index, item ->
            AiJson.requireLength(item.id, 1, 128, "items[$index].id")
            AiJson.requireRange(item.timeMs, 0, null, "items[$index].time_ms")
            AiJson.requireLength(item.nickname, 0, 64, "items[$index].nickname")
            AiJson.requireLength(item.text, 1, 512, "items[$index].text")
        }
    }

    // ---- Status / Result / Failure ----

    fun decodeStatus(json: String): AiJobStatus {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            setOf(
                "schema_version",
                "job_id",
                "status",
                "revision",
                "result_version",
                "progress",
                "modules",
                "warnings",
                "error",
            ),
        )
        return AiJobStatus(
            schemaVersion = AiJson.int(obj, "schema_version").also(::requireSchemaVersion),
            jobId = AiJson.string(obj, "job_id").also { AiJson.requireLength(it, 1, 128, "job_id") },
            status = decodeJobState(AiJson.string(obj, "status")),
            revision = AiJson.long(obj, "revision"),
            resultVersion = AiJson.long(obj, "result_version"),
            progress = AiJson.nullableInt(obj, "progress"),
            modules = decodeModules(AiJson.objectValue(obj, "modules")),
            warnings = AiJson.stringList(AiJson.array(obj, "warnings"), "warnings"),
            error = AiJson.nullableObject(obj, "error")?.let(::decodeError),
        )
    }

    fun encodeStatus(status: AiJobStatus): String {
        requireSchemaVersion(status.schemaVersion)
        val obj = JSONObject()
            .put("schema_version", status.schemaVersion)
            .put("job_id", status.jobId)
            .put("status", status.status.wireValue)
            .put("revision", status.revision)
            .put("result_version", status.resultVersion)
            .put("progress", status.progress ?: JSONObject.NULL)
            .put("modules", encodeModules(status.modules))
            .put("warnings", AiJson.stringArray(status.warnings))
            .put("error", status.error?.let(::encodeError) ?: JSONObject.NULL)
        return obj.toString()
    }

    private fun encodeModules(modules: AiModules): JSONObject =
        JSONObject()
            .put("transcript", modules.transcript.wireValue)
            .put("summary", modules.summary.wireValue)
            .put("highlights", modules.highlights.wireValue)

    private fun decodeModules(obj: JSONObject): AiModules {
        AiJson.checkKeys(obj, setOf("transcript", "summary", "highlights"))
        return AiModules(
            transcript = decodeModuleState(AiJson.string(obj, "transcript")),
            summary = decodeModuleState(AiJson.string(obj, "summary")),
            highlights = decodeModuleState(AiJson.string(obj, "highlights")),
        )
    }

    private fun decodeModuleState(value: String): AiModuleState =
        AiModuleState.fromWire(value) ?: throw AiContractException("module 状态非法：$value")

    private fun decodeJobState(value: String): AiJobState =
        AiJobState.fromWire(value) ?: throw AiContractException("任务状态非法：$value")

    private fun decodeError(obj: JSONObject): AiErrorInfo {
        AiJson.checkKeys(obj, setOf("code", "message", "retryable", "request_id"))
        return AiErrorInfo(
            code = AiJson.string(obj, "code").also { AiJson.requireLength(it, 1, 128, "error.code") },
            message = AiJson.string(obj, "message"),
            retryable = AiJson.boolean(obj, "retryable"),
            requestId = AiJson.string(obj, "request_id").also { AiJson.requireLength(it, 1, 128, "error.request_id") },
        )
    }

    private fun encodeError(error: AiErrorInfo): JSONObject =
        JSONObject()
            .put("code", error.code)
            .put("message", error.message)
            .put("retryable", error.retryable)
            .put("request_id", error.requestId)

    fun decodeFailure(json: String): AiErrorInfo = decodeError(AiJson.parseObject(json).let { root ->
        AiJson.checkKeys(root, setOf("error"))
        AiJson.objectValue(root, "error")
    })

    /** AI-04 `GET /analysis-jobs/by-live/{live_id}` 严格响应解码。 */
    fun decodeLiveLookup(json: String): AiLiveLookup {
        val obj = AiJson.parseObject(json)
        val base = setOf("schema_version", "live_id", "status")
        val statusWire = AiJson.string(obj, "status")
        val status = AiLiveLookupStatus.fromWire(statusWire)
            ?: throw AiContractException("status 非法：$statusWire")
        requireSchemaVersion(AiJson.int(obj, "schema_version"))
        val liveId = AiJson.string(obj, "live_id")
        if (!AiLiveLookupRules.isValidLiveId(liveId)) throw AiContractException("live_id 非法")
        if (status == AiLiveLookupStatus.NotFound) {
            AiJson.checkKeys(obj, required = base)
            return AiLiveLookup(liveId = liveId, status = status)
        }
        AiJson.checkKeys(
            obj,
            required = base + setOf(
                "job_id",
                "job_status",
                "revision",
                "result_version",
                "modules",
                "warnings",
            ),
            optional = setOf("error", "result"),
        )
        val jobId = AiJson.string(obj, "job_id")
        AiJson.requireLength(jobId, 1, 128, "job_id")
        val jobStatus = decodeJobState(AiJson.string(obj, "job_status"))
        val revision = AiJson.long(obj, "revision").also { AiJson.requireRange(it, 0, null, "revision") }
        val resultVersion = AiJson.long(obj, "result_version")
            .also { AiJson.requireRange(it, 0, null, "result_version") }
        val modules = decodeModules(AiJson.objectValue(obj, "modules"))
        val warnings = AiJson.stringList(AiJson.array(obj, "warnings"), "warnings")
        val error = if (obj.has("error") && !obj.isNull("error")) {
            decodeError(AiJson.objectValue(obj, "error"))
        } else {
            null
        }
        val result = if (obj.has("result") && !obj.isNull("result")) {
            decodeResult(AiJson.objectValue(obj, "result").toString())
        } else {
            null
        }
        if (result != null) {
            if (result.jobId != jobId) throw AiContractException("结果与 job_id 不一致")
            if (result.resultVersion != resultVersion) {
                throw AiContractException("结果与 result_version 不一致")
            }
        }
        if (status == AiLiveLookupStatus.Completed && result == null) {
            throw AiContractException("completed 缺少 result")
        }
        return AiLiveLookup(
            liveId = liveId,
            status = status,
            jobId = jobId,
            jobStatus = jobStatus,
            revision = revision,
            resultVersion = resultVersion,
            modules = modules,
            warnings = warnings,
            error = error,
            result = result,
        )
    }

    // ---- Cloud highlight reviews (AI-04 Review Fix 01) ----

    fun encodeHighlightReviewUpdate(request: AiCloudReviewUpdate): String {
        AiJson.requireRange(request.expectedReviewVersion, 0, Long.MAX_VALUE, "expected_review_version")
        AiJson.requireRange(request.baseResultVersion, 1, Long.MAX_VALUE, "base_result_version")
        request.edited?.let { range ->
            AiJson.requireRange(range.startMs, 0, MAX_DURATION_MS, "edited_start_ms")
            AiJson.requireRange(range.endMs, 1, MAX_DURATION_MS, "edited_end_ms")
            if (range.endMs <= range.startMs) throw AiContractException("编辑区间非法")
        }
        return JSONObject()
            .put("expected_review_version", request.expectedReviewVersion)
            .put("base_result_version", request.baseResultVersion)
            .put("status", request.status.wire)
            .apply {
                request.edited?.let { range ->
                    put("edited_start_ms", range.startMs)
                    put("edited_end_ms", range.endMs)
                }
            }
            .toString()
    }

    fun encodeHighlightReviewBatchUpdate(request: AiCloudReviewBatchUpdate): String {
        AiJson.requireRange(request.baseResultVersion, 1, Long.MAX_VALUE, "base_result_version")
        if (request.reviews.isEmpty()) throw AiContractException("reviews 不能为空")
        if (request.reviews.size > 100) throw AiContractException("reviews 超过上限")
        val ids = HashSet<String>()
        val array = JSONArray()
        for (item in request.reviews) {
            AiJson.requireLength(item.highlightId, 1, 128, "highlight_id")
            if (!ids.add(item.highlightId)) throw AiContractException("highlight_id 重复")
            AiJson.requireRange(item.expectedReviewVersion, 0, Long.MAX_VALUE, "expected_review_version")
            item.edited?.let { range ->
                AiJson.requireRange(range.startMs, 0, MAX_DURATION_MS, "edited_start_ms")
                AiJson.requireRange(range.endMs, 1, MAX_DURATION_MS, "edited_end_ms")
                if (range.endMs <= range.startMs) throw AiContractException("编辑区间非法")
            }
            array.put(
                JSONObject()
                    .put("highlight_id", item.highlightId)
                    .put("expected_review_version", item.expectedReviewVersion)
                    .put("status", item.status.wire)
                    .apply {
                        item.edited?.let { range ->
                            put("edited_start_ms", range.startMs)
                            put("edited_end_ms", range.endMs)
                        }
                    },
            )
        }
        return JSONObject()
            .put("base_result_version", request.baseResultVersion)
            .put("reviews", array)
            .toString()
    }

    fun decodeHighlightReview(json: String): AiCloudHighlightReview =
        decodeCloudReview(AiJson.parseObject(json))

    fun decodeHighlightReviews(json: String): AiCloudReviewSnapshot {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(obj, setOf("schema_version", "job_id", "result_version", "reviews"))
        requireSchemaVersion(AiJson.int(obj, "schema_version"))
        val jobId = AiJson.string(obj, "job_id")
        AiJson.requireLength(jobId, 1, 128, "job_id")
        val resultVersion = AiJson.long(obj, "result_version")
        AiJson.requireRange(resultVersion, 0, null, "result_version")
        val array = AiJson.array(obj, "reviews")
        AiJson.requireMaxItems(array.length(), 100, "reviews")
        val reviews = ArrayList<AiCloudHighlightReview>(array.length())
        for (index in 0 until array.length()) {
            val item = array.opt(index)
            if (item !is JSONObject) throw AiContractException("reviews[$index] 必须为对象")
            reviews += decodeCloudReview(item)
        }
        return AiCloudReviewSnapshot(jobId = jobId, resultVersion = resultVersion, reviews = reviews)
    }

    private fun decodeCloudReview(obj: JSONObject): AiCloudHighlightReview {
        AiJson.checkKeys(
            obj,
            required = setOf(
                "highlight_id",
                "status",
                "base_result_version",
                "result_version",
                "review_version",
                "updated_at_ms",
            ),
            optional = setOf("edited_start_ms", "edited_end_ms", "conflict"),
        )
        val highlightId = AiJson.string(obj, "highlight_id")
        AiJson.requireLength(highlightId, 1, 128, "highlight_id")
        val statusWire = AiJson.string(obj, "status")
        val status = AiReviewStatus.fromWire(statusWire)
            ?: throw AiContractException("status 非法：$statusWire")
        val hasStart = obj.has("edited_start_ms") && !obj.isNull("edited_start_ms")
        val hasEnd = obj.has("edited_end_ms") && !obj.isNull("edited_end_ms")
        if (hasStart != hasEnd) throw AiContractException("编辑区间不完整")
        val edited = if (hasStart && hasEnd) {
            val start = AiJson.long(obj, "edited_start_ms")
            val end = AiJson.long(obj, "edited_end_ms")
            AiJson.requireRange(start, 0, MAX_DURATION_MS, "edited_start_ms")
            AiJson.requireRange(end, 1, MAX_DURATION_MS, "edited_end_ms")
            if (end <= start) throw AiContractException("编辑区间非法")
            AiTimeRange(start, end)
        } else {
            null
        }
        val base = AiJson.long(obj, "base_result_version")
            .also { AiJson.requireRange(it, 1, null, "base_result_version") }
        val resultVersion = AiJson.long(obj, "result_version")
            .also { AiJson.requireRange(it, 1, null, "result_version") }
        val reviewVersion = AiJson.long(obj, "review_version")
            .also { AiJson.requireRange(it, 1, null, "review_version") }
        val updatedAt = AiJson.long(obj, "updated_at_ms")
            .also { AiJson.requireRange(it, 0, null, "updated_at_ms") }
        val conflict = AiJson.optString(obj, "conflict")
        return AiCloudHighlightReview(
            highlightId = highlightId,
            status = status,
            edited = edited,
            baseResultVersion = base,
            resultVersion = resultVersion,
            reviewVersion = reviewVersion,
            updatedAtMs = updatedAt,
            conflict = conflict,
        )
    }

    fun decodeResult(json: String): AiAnalysisResult {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            setOf(
                "source_id",
                "source_fingerprint",
                "duration_ms",
                "schema_version",
                "job_id",
                "result_version",
                "time_base",
                "summary",
                "highlights",
                "modules",
                "warnings",
                "provenance",
            ),
        )
        val sourceId = AiJson.string(obj, "source_id")
        val fingerprint = AiJson.string(obj, "source_fingerprint")
        AiJson.requireLength(sourceId, 1, 128, "source_id")
        AiJson.requireLength(fingerprint, 1, 128, "source_fingerprint")
        val durationMs = AiJson.long(obj, "duration_ms")
        AiJson.requireRange(durationMs, 1, MAX_DURATION_MS, "duration_ms")
        val jobId = AiJson.string(obj, "job_id")
        AiJson.requireLength(jobId, 1, 128, "job_id")
        val timeBase = AiJson.string(obj, "time_base")
        if (timeBase != "source_video_ms") throw AiContractException("time_base 必须为 source_video_ms")
        val highlightsArray = AiJson.array(obj, "highlights")
        val highlights = ArrayList<AiHighlight>(highlightsArray.length())
        for (index in 0 until highlightsArray.length()) {
            val item = highlightsArray.opt(index)
            if (item !is JSONObject) throw AiContractException("highlights[$index] 必须为对象")
            highlights += decodeHighlight(item, index)
        }
        return AiAnalysisResult(
            schemaVersion = AiJson.int(obj, "schema_version").also(::requireSchemaVersion),
            jobId = jobId,
            resultVersion = AiJson.long(obj, "result_version"),
            sourceId = sourceId,
            sourceFingerprint = fingerprint,
            durationMs = durationMs,
            timeBase = timeBase,
            summary = decodeSummary(AiJson.objectValue(obj, "summary")),
            highlights = highlights,
            modules = decodeModules(AiJson.objectValue(obj, "modules")),
            warnings = AiJson.stringList(AiJson.array(obj, "warnings"), "warnings"),
            provenance = decodeProvenance(AiJson.objectValue(obj, "provenance")),
        )
    }

    fun encodeResult(result: AiAnalysisResult): String {
        requireSchemaVersion(result.schemaVersion)
        val highlights = JSONArray()
        result.highlights.forEach { highlights.put(encodeHighlight(it)) }
        val obj = JSONObject()
            .put("source_id", result.sourceId)
            .put("source_fingerprint", result.sourceFingerprint)
            .put("duration_ms", result.durationMs)
            .put("schema_version", result.schemaVersion)
            .put("job_id", result.jobId)
            .put("result_version", result.resultVersion)
            .put("time_base", result.timeBase)
            .put("summary", encodeSummary(result.summary))
            .put("highlights", highlights)
            .put("modules", encodeModules(result.modules))
            .put("warnings", AiJson.stringArray(result.warnings))
            .put("provenance", encodeProvenance(result.provenance))
        return obj.toString()
    }

    private fun decodeSummary(obj: JSONObject): AiSummary {
        AiJson.checkKeys(obj, setOf("overview", "chapters"))
        val overview = AiJson.string(obj, "overview")
        AiJson.requireLength(overview, 1, 4096, "summary.overview")
        val array = AiJson.array(obj, "chapters")
        AiJson.requireMaxItems(array.length(), MAX_CHAPTERS, "summary.chapters")
        val chapters = ArrayList<AiSummaryChapter>(array.length())
        for (index in 0 until array.length()) {
            val chapter = array.opt(index)
            if (chapter !is JSONObject) throw AiContractException("chapters[$index] 必须为对象")
            chapters += decodeChapter(chapter, index)
        }
        return AiSummary(overview, chapters)
    }

    private fun decodeChapter(obj: JSONObject, index: Int): AiSummaryChapter {
        AiJson.checkKeys(obj, setOf("start_ms", "end_ms", "title", "description"))
        val chapter = AiSummaryChapter(
            startMs = AiJson.long(obj, "start_ms"),
            endMs = AiJson.long(obj, "end_ms"),
            title = AiJson.string(obj, "title"),
            description = AiJson.string(obj, "description"),
        )
        AiJson.requireRange(chapter.startMs, 0, null, "chapters[$index].start_ms")
        AiJson.requireRange(chapter.endMs, 1, MAX_DURATION_MS, "chapters[$index].end_ms")
        AiJson.requireLength(chapter.title, 1, 128, "chapters[$index].title")
        AiJson.requireLength(chapter.description, 1, 1024, "chapters[$index].description")
        return chapter
    }

    private fun encodeSummary(summary: AiSummary): JSONObject {
        val chapters = JSONArray()
        summary.chapters.forEach { chapter ->
            chapters.put(
                JSONObject()
                    .put("start_ms", chapter.startMs)
                    .put("end_ms", chapter.endMs)
                    .put("title", chapter.title)
                    .put("description", chapter.description),
            )
        }
        return JSONObject().put("overview", summary.overview).put("chapters", chapters)
    }

    private fun decodeHighlight(obj: JSONObject, index: Int): AiHighlight {
        AiJson.checkKeys(
            obj,
            required = setOf(
                "start_ms",
                "end_ms",
                "title",
                "id",
                "category",
                "score",
                "reason",
                "evidence_segment_ids",
                "evidence_danmaku_ids",
                "needs_review",
            ),
            optional = setOf("evidence_excerpt"),
        )
        val highlight = AiHighlight(
            id = AiJson.string(obj, "id"),
            startMs = AiJson.long(obj, "start_ms"),
            endMs = AiJson.long(obj, "end_ms"),
            title = AiJson.string(obj, "title"),
            category = AiJson.string(obj, "category"),
            score = AiJson.int(obj, "score"),
            reason = AiJson.string(obj, "reason"),
            evidenceSegmentIds = decodeEvidenceIds(obj, "evidence_segment_ids", index),
            evidenceDanmakuIds = decodeEvidenceIds(obj, "evidence_danmaku_ids", index),
            evidenceExcerpt = AiJson.optString(obj, "evidence_excerpt"),
            needsReview = AiJson.boolean(obj, "needs_review"),
        )
        AiJson.requireLength(highlight.id, 1, 128, "highlights[$index].id")
        AiJson.requireLength(highlight.title, 1, 128, "highlights[$index].title")
        AiJson.requireLength(highlight.category, 1, 128, "highlights[$index].category")
        AiJson.requireLength(highlight.reason, 1, 512, "highlights[$index].reason")
        AiJson.requireRange(highlight.startMs, 0, null, "highlights[$index].start_ms")
        AiJson.requireRange(highlight.endMs, 1, MAX_DURATION_MS, "highlights[$index].end_ms")
        AiJson.requireIntRange(highlight.score, 0, 100, "highlights[$index].score")
        highlight.evidenceExcerpt?.let { AiJson.requireLength(it, 1, 256, "highlights[$index].evidence_excerpt") }
        return highlight
    }

    private fun decodeEvidenceIds(obj: JSONObject, name: String, index: Int): List<String> {
        val array = AiJson.array(obj, name)
        AiJson.requireMaxItems(array.length(), MAX_EVIDENCE_IDS, "highlights[$index].$name")
        val ids = ArrayList<String>(array.length())
        for (position in 0 until array.length()) {
            val item = array.opt(position)
            if (item !is String) throw AiContractException("highlights[$index].$name[$position] 必须为字符串")
            AiJson.requireLength(item, 1, 128, "highlights[$index].$name[$position]")
            ids += item
        }
        return ids
    }

    private fun encodeHighlight(highlight: AiHighlight): JSONObject {
        val obj = JSONObject()
            .put("start_ms", highlight.startMs)
            .put("end_ms", highlight.endMs)
            .put("title", highlight.title)
            .put("id", highlight.id)
            .put("category", highlight.category)
            .put("score", highlight.score)
            .put("reason", highlight.reason)
            .put("evidence_segment_ids", AiJson.stringArray(highlight.evidenceSegmentIds))
            .put("evidence_danmaku_ids", AiJson.stringArray(highlight.evidenceDanmakuIds))
            .put("needs_review", highlight.needsReview)
        highlight.evidenceExcerpt?.let { obj.put("evidence_excerpt", it) }
        return obj
    }

    private fun decodeProvenance(obj: JSONObject): AiProvenance {
        AiJson.checkKeys(obj, setOf("asr_model", "llm_model", "prompt_version"))
        val asr = AiJson.string(obj, "asr_model")
        val llm = AiJson.string(obj, "llm_model")
        val prompt = AiJson.string(obj, "prompt_version")
        AiJson.requireLength(asr, 1, 128, "provenance.asr_model")
        AiJson.requireLength(llm, 1, 128, "provenance.llm_model")
        AiJson.requireLength(prompt, 1, 128, "provenance.prompt_version")
        return AiProvenance(asr, llm, prompt)
    }

    private fun encodeProvenance(provenance: AiProvenance): JSONObject =
        JSONObject()
            .put("asr_model", provenance.asrModel)
            .put("llm_model", provenance.llmModel)
            .put("prompt_version", provenance.promptVersion)

    // ---- Local persistence codecs ----

    fun encodeSnapshot(snapshot: AiJobSnapshot): String {
        val obj = JSONObject()
            .put("snapshot_version", SNAPSHOT_SCHEMA_VERSION)
            .put("job_id", snapshot.jobId)
            .put("status", JSONObject(encodeStatus(snapshot.status)))
            .put(
                "source",
                snapshot.source?.let { source ->
                    JSONObject()
                        .put("source_id", source.sourceId)
                        .put("source_fingerprint", source.sourceFingerprint)
                        .put("duration_ms", source.durationMs)
                } ?: JSONObject.NULL,
            )
            .put("result", snapshot.result?.let { JSONObject(encodeResult(it)) } ?: JSONObject.NULL)
            .put("result_version", snapshot.resultVersion)
            .put("result_sync_pending", snapshot.resultSyncPending)
            .put("updated_at_ms", snapshot.updatedAtMs)
        return obj.toString()
    }

    fun decodeSnapshot(json: String): AiJobSnapshot {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            setOf(
                "snapshot_version",
                "job_id",
                "status",
                "source",
                "result",
                "result_version",
                "result_sync_pending",
                "updated_at_ms",
            ),
        )
        if (AiJson.int(obj, "snapshot_version") != SNAPSHOT_SCHEMA_VERSION) {
            throw AiContractException("snapshot_version 不受支持")
        }
        val jobId = AiJson.string(obj, "job_id")
        val status = decodeStatus(AiJson.objectValue(obj, "status").toString())
        if (status.jobId != jobId) throw AiContractException("快照 job_id 与状态不一致")
        val source = AiJson.nullableObject(obj, "source")?.let { sourceObj ->
            AiJson.checkKeys(sourceObj, setOf("source_id", "source_fingerprint", "duration_ms"))
            AiSourceIdentity(
                sourceId = AiJson.string(sourceObj, "source_id"),
                sourceFingerprint = AiJson.string(sourceObj, "source_fingerprint"),
                durationMs = AiJson.long(sourceObj, "duration_ms"),
            )
        }
        val result = AiJson.nullableObject(obj, "result")?.let { decodeResult(it.toString()) }
        if (result != null && result.jobId != jobId) throw AiContractException("快照 job_id 与结果不一致")
        val resultVersion = AiJson.long(obj, "result_version")
        if (result != null && resultVersion != result.resultVersion) {
            throw AiContractException("快照 result_version 与结果不一致")
        }
        if (result == null && resultVersion != 0L) throw AiContractException("快照缺少结果但记录版本")
        return AiJobSnapshot(
            jobId = jobId,
            status = status,
            source = source,
            result = result,
            resultVersion = resultVersion,
            resultSyncPending = AiJson.boolean(obj, "result_sync_pending"),
            updatedAtMs = AiJson.long(obj, "updated_at_ms"),
        )
    }

    fun encodeOperationRecord(record: AiOperationRecord): String {
        require(isValidIdempotencyKey(record.idempotencyKey)) { "idempotency_key 非法" }
        return JSONObject()
            .put("operation_id", record.operationId)
            .put("kind", record.kind.name)
            .put("idempotency_key", record.idempotencyKey)
            .put("request_snapshot", record.requestSnapshot)
            .put("state", record.state.name)
            .put("job_id", record.jobId ?: JSONObject.NULL)
            .put("updated_at_ms", record.updatedAtMs)
            .put("uncertain", record.uncertain)
            .put("dispatched", record.dispatched)
            .toString()
    }

    fun decodeOperationRecord(json: String): AiOperationRecord {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(
            obj,
            required = setOf("operation_id", "kind", "idempotency_key", "request_snapshot", "state", "job_id", "updated_at_ms"),
            optional = setOf("uncertain", "dispatched"),
        )
        val key = AiJson.string(obj, "idempotency_key")
        if (!isValidIdempotencyKey(key)) throw AiContractException("idempotency_key 非法")
        val kindName = AiJson.string(obj, "kind")
        val kind = AiOperationKind.entries.firstOrNull { it.name == kindName }
            ?: throw AiContractException("操作类型非法：$kindName")
        val stateName = AiJson.string(obj, "state")
        val state = AiOperationState.entries.firstOrNull { it.name == stateName }
            ?: throw AiContractException("操作状态非法：$stateName")
        return AiOperationRecord(
            operationId = AiJson.string(obj, "operation_id"),
            kind = kind,
            idempotencyKey = key,
            requestSnapshot = AiJson.string(obj, "request_snapshot"),
            state = state,
            jobId = AiJson.nullableString(obj, "job_id"),
            updatedAtMs = AiJson.long(obj, "updated_at_ms"),
            uncertain = if (obj.has("uncertain")) AiJson.boolean(obj, "uncertain") else false,
            dispatched = if (obj.has("dispatched")) AiJson.boolean(obj, "dispatched") else false,
        )
    }

    fun encodeCredentials(credentials: StoredAiCredentials): String =
        JSONObject()
            .put("server", credentials.scope.server.baseUrl)
            .put("account", credentials.scope.account)
            .put("access_token", credentials.accessToken)
            .put("expires_at_ms", credentials.expiresAtMs)
            .toString()

    fun decodeCredentials(json: String): StoredAiCredentials {
        val obj = AiJson.parseObject(json)
        AiJson.checkKeys(obj, setOf("server", "account", "access_token", "expires_at_ms"))
        val server = AiServiceAddress.parse(AiJson.string(obj, "server"))
            ?: throw AiContractException("凭据服务地址非法")
        val account = AiJson.string(obj, "account")
        if (account.isEmpty() || account != normalizeAiAccount(account)) {
            throw AiContractException("凭据账号标识非法")
        }
        return StoredAiCredentials(
            scope = AiAccountScope(server, account),
            accessToken = AiJson.string(obj, "access_token"),
            expiresAtMs = AiJson.long(obj, "expires_at_ms"),
        )
    }

    // ---- Shared validators ----

    private fun requireSchemaVersion(version: Int) {
        if (version != SUPPORTED_SCHEMA_VERSION) {
            throw AiContractException("schema_version 不受支持：$version")
        }
    }

    private fun requireAudioConstants(format: String, mime: String, codec: String) {
        if (format != "m4a") throw AiContractException("format 必须为 m4a")
        if (mime != "audio/mp4") throw AiContractException("mime 必须为 audio/mp4")
        if (codec != "aac") throw AiContractException("codec 必须为 aac")
    }

    private fun intValue(value: Any?, name: String): Int = when (value) {
        is Int -> value
        is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) value.toInt() else {
            throw AiContractException("$name 超出整数范围")
        }
        else -> throw AiContractException("$name 必须为整数")
    }
}
