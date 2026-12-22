package com.pockt48.lrc_to_cc_video.data.replay

import com.pockt48.lrc_to_cc_video.domain.model.ReplaySegment
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/**
 * 单个已完成分片的权威证明：来源身份（URL 指纹 + HLS media sequence）+ 文件长度 + SHA-256。
 * 旧版本只含 index/bytes/sha256 的条目因缺少来源身份，解码时会被丢弃，从而不会被误复用。
 */
internal data class ReplaySegmentProof(
    val index: Int,
    val urlFingerprint: String,
    val mediaSequence: Long?,
    val bytes: Long,
    val sha256: String,
)

/** 分片证据清单的持久化编解码与文件摘要计算。 */
internal object ReplaySegmentManifest {
    fun encode(proofs: Map<Int, ReplaySegmentProof>): String {
        val array = JSONArray()
        proofs.toSortedMap().values.forEach { proof ->
            if (!isValidProof(proof)) return@forEach
            val obj = JSONObject()
                .put("index", proof.index)
                .put("urlFingerprint", proof.urlFingerprint.lowercase())
                .put("bytes", proof.bytes)
                .put("sha256", proof.sha256.lowercase())
            proof.mediaSequence?.let { obj.put("mediaSequence", it) }
            array.put(obj)
        }
        return array.toString()
    }

    fun decode(raw: String?): Map<Int, ReplaySegmentProof> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val array = JSONArray(raw)
            val result = LinkedHashMap<Int, ReplaySegmentProof>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val index = obj.optInt("index", -1)
                val bytes = obj.optLong("bytes", -1L)
                val sha = obj.optString("sha256", "").lowercase()
                val fingerprint = obj.optString("urlFingerprint", "").lowercase()
                // 历史 manifest 缺少来源身份字段：不得自动认定为完整可信，直接忽略该条目。
                if (!ReplaySegmentIdentity.isValidFingerprint(fingerprint)) continue
                val mediaSequence = if (obj.has("mediaSequence") && !obj.isNull("mediaSequence")) {
                    val value = obj.optLong("mediaSequence", -1L)
                    if (value < 0L) continue
                    value
                } else {
                    null
                }
                if (index < 0 || bytes <= 0L || sha.length != SHA256_HEX_LENGTH) continue
                val proof = ReplaySegmentProof(index, fingerprint, mediaSequence, bytes, sha)
                if (!isValidProof(proof)) continue
                result[index] = proof
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** 计算已完成分片的来源身份 + 长度 + SHA-256；缺少可靠来源身份时返回 null（不生成证明）。 */
    fun proofFor(file: File, segment: ReplaySegment): ReplaySegmentProof? =
        proofFor(file, segment.index, segment.sourceFingerprint, segment.mediaSequence)

    fun proofFor(
        file: File,
        index: Int,
        urlFingerprint: String,
        mediaSequence: Long?,
    ): ReplaySegmentProof? {
        if (!ReplaySegmentIdentity.isValidFingerprint(urlFingerprint)) return null
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            file.inputStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    total += read
                }
            }
            ReplaySegmentProof(
                index = index,
                urlFingerprint = urlFingerprint.lowercase(),
                mediaSequence = mediaSequence,
                bytes = total,
                sha256 = digest.digest().toHex(),
            ).takeIf(::isValidProof)
        } catch (_: Exception) {
            null
        }
    }

    private fun isValidProof(proof: ReplaySegmentProof): Boolean =
        proof.index >= 0 &&
            proof.bytes > 0L &&
            proof.sha256.length == SHA256_HEX_LENGTH &&
            ReplaySegmentIdentity.isValidFingerprint(proof.urlFingerprint) &&
            (proof.mediaSequence == null || proof.mediaSequence >= 0L)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private const val SHA256_HEX_LENGTH = 64
}
