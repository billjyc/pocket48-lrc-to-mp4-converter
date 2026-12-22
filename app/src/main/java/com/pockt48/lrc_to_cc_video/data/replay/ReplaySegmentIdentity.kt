package com.pockt48.lrc_to_cc_video.data.replay

import com.pockt48.lrc_to_cc_video.domain.model.ReplaySegment
import java.security.MessageDigest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * HLS 分片的来源身份：规范化完整 URL 的 SHA-256 + 可用时的 Media Sequence。
 * 仅持久化摘要，不保存原始签名 URL/敏感查询参数；查询参数参与摘要以避免不同媒体资源被误判为同一资源。
 */
internal object ReplaySegmentIdentity {
    private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

    fun fingerprint(url: HttpUrl): String {
        val canonical = url.newBuilder().fragment(null).build().toString()
        return sha256Hex(canonical)
    }

    fun fingerprint(url: String): String? = url.toHttpUrlOrNull()?.let(::fingerprint)

    fun isValidFingerprint(value: String): Boolean = SHA256_HEX.matches(value.lowercase())

    /** 来源身份与媒体序号必须同时匹配；缺失或格式非法都不得视为可信。 */
    fun matchesSource(proof: ReplaySegmentProof, segment: ReplaySegment): Boolean {
        if (!isValidFingerprint(proof.urlFingerprint) || !isValidFingerprint(segment.sourceFingerprint)) {
            return false
        }
        if (!proof.urlFingerprint.equals(segment.sourceFingerprint, ignoreCase = true)) return false
        return proof.mediaSequence == segment.mediaSequence
    }

    private fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
