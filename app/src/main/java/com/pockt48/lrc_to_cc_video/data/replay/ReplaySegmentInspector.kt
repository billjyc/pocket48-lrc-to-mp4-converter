package com.pockt48.lrc_to_cc_video.data.replay

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * 纯文件级分片校验：可脱离 Android 上下文在 JVM 与设备上复用同一判断。
 * 结构有效要求：合法索引文件名、唯一索引、非空、长度为 188 字节整数倍、每个 TS 包同步字节均为 0x47。
 * 完整性已确认要求：权威 journal 清单中存在同索引、同长度、同 SHA-256 的完成证据。
 */
internal object ReplaySegmentInspector {
    private const val TS_PACKET_BYTES = 188
    private const val TS_SYNC_BYTE = 0x47
    private val SEGMENT_NAME = Regex("^(0|[1-9][0-9]*)\\.ts$")

    fun inspect(
        directory: File,
        expectedSegmentCount: Int? = null,
        proofs: Map<Int, ReplaySegmentProof> = emptyMap(),
    ): ReplayDownloadFiles.SegmentInspection {
        if (!directory.isDirectory) return ReplayDownloadFiles.SegmentInspection(reason = "no_segment_dir")
        val entries = directory.listFiles() ?: return ReplayDownloadFiles.SegmentInspection(reason = "no_segments")
        val segments = ArrayList<Pair<Int, File>>()
        val seen = HashSet<Int>()
        for (entry in entries) {
            if (!entry.isFile || !entry.name.endsWith(".ts")) continue
            val match = SEGMENT_NAME.matchEntire(entry.name)
                ?: return ReplayDownloadFiles.SegmentInspection(reason = "invalid_segment_name")
            val index = match.groupValues[1].toIntOrNull()
                ?: return ReplayDownloadFiles.SegmentInspection(reason = "invalid_segment_index")
            if (expectedSegmentCount != null && expectedSegmentCount > 0 && index >= expectedSegmentCount) {
                return ReplayDownloadFiles.SegmentInspection(reason = "invalid_segment_index")
            }
            if (!seen.add(index)) return ReplayDownloadFiles.SegmentInspection(reason = "duplicate_segment_index")
            segments += index to entry
        }
        if (segments.isEmpty()) return ReplayDownloadFiles.SegmentInspection(reason = "no_segments")
        segments.sortBy { it.first }

        var integrityConfirmed = true
        var integrityReason: String? = null
        for ((index, file) in segments) {
            val scan = scanSegment(file)
            if (scan.failure != null) {
                return ReplayDownloadFiles.SegmentInspection(reason = scan.failure)
            }
            val proof = proofs[index]
            val matches = proof != null &&
                proof.bytes == scan.bytes &&
                proof.sha256.equals(scan.sha256, ignoreCase = true)
            if (!matches && integrityConfirmed) {
                integrityConfirmed = false
                integrityReason = if (proof == null) "integrity_unconfirmed" else "integrity_mismatch"
            }
        }
        return ReplayDownloadFiles.SegmentInspection(
            segmentCount = segments.size,
            structureValid = true,
            integrityConfirmed = integrityConfirmed,
            reason = if (integrityConfirmed) null else integrityReason,
        )
    }

    /** 校验单个现有分片是否仍与权威证据一致；不一致时调用方保守重新下载该分片。 */
    fun matchesProof(file: File, proof: ReplaySegmentProof): Boolean {
        if (!file.isFile || file.length() != proof.bytes) return false
        val scan = scanSegment(file)
        return scan.failure == null && scan.bytes == proof.bytes && scan.sha256.equals(proof.sha256, ignoreCase = true)
    }

    private data class SegmentScan(
        val bytes: Long = 0L,
        val sha256: String = "",
        val failure: String? = null,
    )

    private fun scanSegment(file: File): SegmentScan {
        val declaredLength = file.length()
        if (declaredLength <= 0L) return SegmentScan(failure = "empty_segment")
        if (declaredLength % TS_PACKET_BYTES != 0L) return SegmentScan(failure = "truncated_segment")
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(TS_PACKET_BYTES * 2048)
            var total = 0L
            FileInputStream(file).use { input ->
                while (true) {
                    val read = readFully(input, buffer)
                    if (read == 0) break
                    if (read % TS_PACKET_BYTES != 0) return SegmentScan(failure = "truncated_segment")
                    var offset = 0
                    while (offset < read) {
                        if (buffer[offset] != TS_SYNC_BYTE.toByte()) {
                            return SegmentScan(failure = "invalid_segment")
                        }
                        offset += TS_PACKET_BYTES
                    }
                    digest.update(buffer, 0, read)
                    total += read
                }
            }
            if (total <= 0L || total % TS_PACKET_BYTES != 0L) {
                return SegmentScan(failure = if (total <= 0L) "empty_segment" else "truncated_segment")
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            SegmentScan(bytes = total, sha256 = hex)
        } catch (_: IOException) {
            SegmentScan(failure = "segment_io_error")
        } catch (_: Exception) {
            SegmentScan(failure = "segment_io_error")
        }
    }

    private fun readFully(input: FileInputStream, buffer: ByteArray): Int {
        var filled = 0
        while (filled < buffer.size) {
            val read = input.read(buffer, filled, buffer.size - filled)
            if (read < 0) break
            filled += read
        }
        return filled
    }
}
