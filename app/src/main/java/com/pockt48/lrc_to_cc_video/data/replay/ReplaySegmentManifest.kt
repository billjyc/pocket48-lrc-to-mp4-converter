package com.pockt48.lrc_to_cc_video.data.replay

import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

/** 单个已完成分片的权威完整性证据：长度 + SHA-256。 */
internal data class ReplaySegmentProof(
    val index: Int,
    val bytes: Long,
    val sha256: String,
)

/** 分片证据清单的持久化编解码与文件摘要计算。 */
internal object ReplaySegmentManifest {
    fun encode(proofs: Map<Int, ReplaySegmentProof>): String {
        val array = JSONArray()
        proofs.toSortedMap().values.forEach { proof ->
            array.put(
                JSONObject()
                    .put("index", proof.index)
                    .put("bytes", proof.bytes)
                    .put("sha256", proof.sha256),
            )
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
                val sha = obj.optString("sha256", "")
                if (index < 0 || bytes <= 0L || sha.length != SHA256_HEX_LENGTH) continue
                result[index] = ReplaySegmentProof(index, bytes, sha.lowercase())
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /** 计算已完成分片的长度与 SHA-256；读取失败返回 null（保守判定为完整性未确认）。 */
    fun proofFor(file: File, index: Int): ReplaySegmentProof? = try {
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
        ReplaySegmentProof(index, total, digest.digest().toHex())
    } catch (_: Exception) {
        null
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private const val SHA256_HEX_LENGTH = 64
}
