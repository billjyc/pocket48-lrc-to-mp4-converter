package com.pockt48.lrc_to_cc_video.data.video

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import android.util.Log
import java.io.File

/**
 * 读取 MP4 容器 `mvhd` 声明的展示时长（presentation duration）。
 *
 * 含 edit list 的回放（例如口袋48 HLS 下载后 remux 的 MP4）在
 * `MediaMetadataRetriever` / MediaStore 中可能返回媒体时长（`mdhd`），比真实可播放的
 * 展示时间轴长（G3/G4 实测约 1.6s）。展示时长以 `mvhd` 为准，用于约束编辑区间与导出终点，
 * 避免把超出源可播放末尾的时间段作为时钟补帧。解析失败、缺少 `mvhd` 或碎片化 MP4
 * （`mvhd` 时长为 0）时返回 null，由调用方回退到原有读取结果。
 */
internal object Mp4PresentationDuration {
    private const val TAG = "Mp4PresentationDuration"
    private const val MAX_BOXES = 4096
    private const val MVHD_V0_SIZE = 20
    private const val MVHD_V1_SIZE = 32
    private const val UNKNOWN_V0_DURATION = 0xffffffffL

    fun read(context: Context, uri: Uri, path: String?): Long? {
        return try {
            val descriptor = if (path != null) {
                ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
            } ?: return null
            descriptor.use { readFromDescriptor(it) }
        } catch (error: Exception) {
            Log.w(TAG, "无法读取 MP4 展示时长", error)
            null
        }
    }

    internal fun readFromDescriptor(descriptor: ParcelFileDescriptor): Long? {
        val fd = descriptor.fileDescriptor
        val size = Os.fstat(fd).st_size
        if (size < 8) return null
        return parse(size) { offset, length ->
            if (offset < 0 || length <= 0 || offset + length > size) return@parse null
            val buffer = ByteArray(length)
            var read = 0
            while (read < length) {
                val count = try {
                    Os.pread(fd, buffer, read, length - read, offset + read)
                } catch (error: Exception) {
                    Log.w(TAG, "读取 MP4 box 失败", error)
                    return@parse null
                }
                if (count <= 0) return@parse null
                read += count
            }
            buffer
        }
    }

    /** 纯字节解析，供 JVM 单元测试直接验证；read(offset, length) 返回 null 表示越界或不可读。 */
    internal fun parse(fileSize: Long, read: (offset: Long, length: Int) -> ByteArray?): Long? {
        if (fileSize < 8) return null
        var offset = 0L
        var guard = 0
        while (offset + 8 <= fileSize && guard++ < MAX_BOXES) {
            val header = readBoxHeader(offset, fileSize, read) ?: return null
            if (header.type == "moov") {
                return parseMovieHeader(offset + header.headerSize, offset + header.size, read)
            }
            if (header.size < header.headerSize) return null
            offset += header.size
        }
        return null
    }

    private data class BoxHeader(val type: String, val headerSize: Long, val size: Long)

    private fun readBoxHeader(
        offset: Long,
        limit: Long,
        read: (offset: Long, length: Int) -> ByteArray?,
    ): BoxHeader? {
        if (offset + 8 > limit) return null
        val base = read(offset, 8) ?: return null
        val size32 = u32(base, 0)
        val type = String(base, 4, 4, Charsets.US_ASCII)
        val headerSize: Long
        val size: Long
        when (size32) {
            1L -> {
                if (offset + 16 > limit) return null
                val large = read(offset + 8, 8) ?: return null
                headerSize = 16
                size = u64(large, 0)
            }
            0L -> {
                headerSize = 8
                size = limit - offset
            }
            else -> {
                headerSize = 8
                size = size32
            }
        }
        if (size < headerSize || size > limit - offset) return null
        return BoxHeader(type, headerSize, size)
    }

    private fun parseMovieHeader(
        start: Long,
        end: Long,
        read: (offset: Long, length: Int) -> ByteArray?,
    ): Long? {
        var offset = start
        var guard = 0
        while (offset + 8 <= end && guard++ < MAX_BOXES) {
            val header = readBoxHeader(offset, end, read) ?: return null
            if (header.type == "mvhd") {
                val payloadSize = minOf(header.size - header.headerSize, MVHD_V1_SIZE.toLong()).toInt()
                if (payloadSize < MVHD_V0_SIZE) return null
                val payload = read(offset + header.headerSize, payloadSize) ?: return null
                return when (payload[0].toInt() and 0xff) {
                    0 -> {
                        val timescale = u32(payload, 12)
                        val duration = u32(payload, 16)
                        if (duration == UNKNOWN_V0_DURATION) null else microsOf(timescale, duration)
                    }
                    1 -> {
                        if (payloadSize < MVHD_V1_SIZE) return null
                        val timescale = u32(payload, 20)
                        val duration = u64(payload, 24)
                        microsOf(timescale, duration)
                    }
                    else -> null
                }
            }
            offset += header.size
        }
        return null
    }

    private fun microsOf(timescale: Long, duration: Long): Long? {
        if (timescale <= 0 || duration <= 0) return null
        if (duration > Long.MAX_VALUE / 1_000_000L) return null
        return (duration * 1_000_000L / timescale).takeIf { it > 0 }
    }

    private fun u32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)

    private fun u64(bytes: ByteArray, offset: Int): Long {
        val high = u32(bytes, offset)
        val low = u32(bytes, offset + 4)
        if (high > 0x7fffffffL) return Long.MAX_VALUE
        return (high shl 32) or low
    }
}
