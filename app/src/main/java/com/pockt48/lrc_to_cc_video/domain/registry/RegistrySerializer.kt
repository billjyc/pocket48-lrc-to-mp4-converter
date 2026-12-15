package com.pockt48.lrc_to_cc_video.domain.registry

import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.policy.EncoderIdentityNormalizer
import com.pockt48.lrc_to_cc_video.domain.policy.EncoderNormalizationResult
import com.pockt48.lrc_to_cc_video.domain.policy.VerifiedOutputRecordOrder
import java.security.MessageDigest

private const val HEX = "0123456789abcdef"

/**
 * Registry 规范化 JSON 序列化与 SHA-256。
 * 只负责字节表示（字段顺序、转义、规范化排序），不负责业务有效性校验（校验在快照构建层）。
 */
internal object RegistrySerializer {

    fun canonicalText(schemaVersion: Int, records: List<VerifiedOutputRecord>): String {
        val normalized = records.map(::normalizeRecord).sortedWith(VerifiedOutputRecordOrder.comparator)
        val sb = StringBuilder()
        sb.append("{\"schemaVersion\":\"").append(schemaVersion.toString()).append("\",\"records\":[")
        normalized.forEachIndexed { index, record ->
            if (index > 0) sb.append(',')
            sb.append(recordJson(record))
        }
        sb.append("]}")
        return sb.toString()
    }

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val v = byte.toInt() and 0xff
            sb.append(HEX[v ushr 4]).append(HEX[v and 0x0f])
        }
        return sb.toString()
    }

    /** 唯一字符串转义规则（§1.2）。孤立代理项拒绝，不替换、不生成哈希。 */
    fun escapeString(value: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when {
                isHighSurrogate(c) -> {
                    if (i + 1 >= value.length || !isLowSurrogate(value[i + 1])) {
                        throw RegistryValidationException("孤立 UTF-16 高代理项")
                    }
                    sb.append("\\u").append(hex4(c.code)).append("\\u").append(hex4(value[i + 1].code))
                    i += 2
                }
                isLowSurrogate(c) -> throw RegistryValidationException("孤立 UTF-16 低代理项")
                else -> {
                    appendChar(sb, c)
                    i += 1
                }
            }
        }
        return sb.toString()
    }

    private fun normalizeRecord(record: VerifiedOutputRecord): VerifiedOutputRecord {
        val encoders = when (val result = EncoderIdentityNormalizer.normalize(record.environment.avcEncoders)) {
            is EncoderNormalizationResult.Normalized -> result.encoders
            is EncoderNormalizationResult.Conflict ->
                throw RegistryValidationException("编码器身份冲突: ${result.conflictingCodecNames}")
        }
        return record.copy(environment = record.environment.copy(avcEncoders = encoders))
    }

    private fun recordJson(record: VerifiedOutputRecord): String {
        val sb = StringBuilder()
        sb.append("{\"device\":").append(deviceJson(record.device))
        sb.append(",\"environment\":").append(environmentJson(record.environment))
        sb.append(",\"encoder\":").append(encoderJson(record.encoder))
        sb.append(",\"spec\":").append(specJson(record.spec))
        sb.append(",\"mode\":\"").append(record.mode.name).append("\"")
        sb.append(",\"evidenceRef\":\"").append(escapeString(record.evidenceRef)).append("\"")
        sb.append(",\"verifiedAtUtc\":\"").append(escapeString(record.verifiedAtUtc)).append("\"")
        sb.append("}")
        return sb.toString()
    }

    private fun deviceJson(device: DeviceIdentity): String = buildString {
        append("{\"manufacturer\":\"").append(RegistrySerializer.escapeString(device.manufacturer)).append("\"")
        append(",\"model\":\"").append(RegistrySerializer.escapeString(device.model)).append("\"")
        append(",\"androidApi\":\"").append(device.androidApi.toString()).append("\"")
        append("}")
    }

    private fun environmentJson(environment: DeviceEnvironmentFingerprint): String = buildString {
        append("{\"buildFingerprint\":")
        append(nullableString(environment.buildFingerprint))
        append(",\"avcEncoders\":[")
        environment.avcEncoders.forEachIndexed { index, encoder ->
            if (index > 0) append(',')
            append(encoderJson(encoder))
        }
        append("]")
        append(",\"media3Version\":")
        append(nullableString(environment.media3Version))
        append(",\"pipelineVersion\":\"").append(environment.pipelineVersion.toString()).append("\"")
        append("}")
    }

    private fun encoderJson(encoder: EncoderIdentity): String = buildString {
        append("{\"codecName\":\"").append(RegistrySerializer.escapeString(encoder.codecName)).append("\"")
        append(",\"hardwareAccelerated\":").append(if (encoder.hardwareAccelerated) "true" else "false")
        append("}")
    }

    private fun specJson(spec: OutputSpec): String = buildString {
        append("{\"width\":\"").append(spec.width.toString()).append("\"")
        append(",\"height\":\"").append(spec.height.toString()).append("\"")
        append(",\"fps\":\"").append(spec.fps.toString()).append("\"")
        append("}")
    }

    private fun nullableString(value: String?): String =
        if (value == null) "null" else "\"${RegistrySerializer.escapeString(value)}\""

    private fun appendChar(sb: StringBuilder, c: Char) {
        val code = c.code
        when {
            code == 0x22 -> sb.append("\\\"")
            code == 0x5C -> sb.append("\\\\")
            code == 0x08 -> sb.append("\\b")
            code == 0x09 -> sb.append("\\t")
            code == 0x0A -> sb.append("\\n")
            code == 0x0C -> sb.append("\\f")
            code == 0x0D -> sb.append("\\r")
            code < 0x20 -> sb.append("\\u").append(hex4(code))
            code in 0x20..0x7E -> sb.append(c)
            code == 0x7F -> sb.append("\\u007f")
            else -> sb.append("\\u").append(hex4(code))
        }
    }

    private fun isHighSurrogate(c: Char): Boolean = c.code in 0xD800..0xDBFF

    private fun isLowSurrogate(c: Char): Boolean = c.code in 0xDC00..0xDFFF

    private fun hex4(value: Int): String {
        val v = value and 0xffff
        return String(
            charArrayOf(
                HEX[(v ushr 12) and 0xf],
                HEX[(v ushr 8) and 0xf],
                HEX[(v ushr 4) and 0xf],
                HEX[v and 0xf],
            ),
        )
    }
}
