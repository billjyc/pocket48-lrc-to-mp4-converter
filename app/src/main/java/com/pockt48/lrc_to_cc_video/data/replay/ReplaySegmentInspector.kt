package com.pockt48.lrc_to_cc_video.data.replay

import java.io.File
import java.io.IOException

/** 纯文件级分片校验：可脱离 Android 上下文在 JVM 与设备上复用同一判断。 */
internal object ReplaySegmentInspector {
    private const val TS_PACKET_BYTES = 188L
    private const val TS_SYNC_BYTE = 0x47

    fun inspect(directory: File): ReplayDownloadFiles.SegmentInspection {
        if (!directory.isDirectory) return ReplayDownloadFiles.SegmentInspection(reason = "no_segment_dir")
        val files = directory.listFiles { file -> file.isFile && file.name.endsWith(".ts") }
            ?.sortedBy { it.name } ?: return ReplayDownloadFiles.SegmentInspection(reason = "no_segments")
        if (files.isEmpty()) return ReplayDownloadFiles.SegmentInspection(reason = "no_segments")
        for (file in files) {
            val length = file.length()
            if (length <= 0L) return ReplayDownloadFiles.SegmentInspection(reason = "empty_segment")
            if (length % TS_PACKET_BYTES != 0L) {
                return ReplayDownloadFiles.SegmentInspection(reason = "truncated_segment")
            }
            val first = try {
                file.inputStream().use { it.read() }
            } catch (_: IOException) {
                -1
            }
            if (first != TS_SYNC_BYTE) return ReplayDownloadFiles.SegmentInspection(reason = "invalid_segment")
        }
        return ReplayDownloadFiles.SegmentInspection(segmentCount = files.size, valid = true)
    }
}
