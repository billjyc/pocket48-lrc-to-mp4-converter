package com.pockt48.lrc_to_cc_video.data.export.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.container.Mp4Box
import androidx.media3.container.Mp4Box.ContainerBox
import androidx.media3.container.Mp4Box.LeafBox
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ForwardingExtractorInput
import androidx.media3.extractor.GaplessInfoHolder
import androidx.media3.extractor.mp4.BoxParser
import androidx.media3.extractor.mp4.Sniffer
import androidx.media3.extractor.mp4.Track
import java.nio.ByteBuffer

internal data class AudioEdit(
    val delayFrames: Int?,
    val endUs: Long?,
    val emptyEditsUs: List<LongRange> = emptyList(),
) {
    // 长裁切时首个 AAC 包可包含负 PTS 的预卷及有效采样。Media3 转码会丢掉整个负 PTS 包。
    // 提取和解码分属不同线程，仅在送解码器时将此包标成零，PCM 交集计算前再还原。
    @Volatile private var prerollUs = 0L

    fun decoderTimeUs(timeUs: Long): Long {
        if (timeUs >= 0) return timeUs
        if (prerollUs == 0L) prerollUs = timeUs
        return if (timeUs == prerollUs) 0L else timeUs
    }

    fun sourceTimeUs(timeUs: Long): Long = if (timeUs == 0L) prerollUs else timeUs
}

/**
 * Media3 1.11.1 的 Mp4Extractor 会将最后一条轨道的 GaplessInfoHolder 应用到全部音轨。
 * 只在读取 moov 时借用提取器读入的叶节点，用独立游标交还给同一版 BoxParser。
 * 不写源文件、不另开 URI、不读取 mdat。多音轨才需要再解析采样表，按 tkhd ID 对应 Format.id。
 */
@OptIn(markerClass = [UnstableApi::class])
internal class Mp4AudioEdits {
    private val tracks = mutableListOf<TrackBoxes>()
    private var movieHeader: LeafBox? = null
    private var quickTime: Boolean? = null
    private var edits: Map<String, AudioEdit>? = null

    fun observe(input: ExtractorInput): ExtractorInput {
        if (edits != null) return input
        return object : ForwardingExtractorInput(input) {
            override fun readFully(target: ByteArray, offset: Int, length: Int, allowEndOfInput: Boolean): Boolean {
                val read = super.readFully(target, offset, length, allowEndOfInput)
                if (read && length == Mp4Box.HEADER_SIZE && edits == null) {
                    when (ByteBuffer.wrap(target).getInt(offset + 4)) {
                        Mp4Box.TYPE_trak -> tracks.add(TrackBoxes())
                        // 与 Mp4Extractor 一致，旧版 QuickTime 可以在没有 ftyp 时先出现 mdat。
                        Mp4Box.TYPE_mdat -> if (quickTime == null) quickTime = true
                    }
                }
                return read
            }

            override fun readFully(target: ByteArray, offset: Int, length: Int) {
                super.readFully(target, offset, length)
                // Mp4Extractor.readAtomPayload 在叶节点缓冲区前保留完整的 8 字节头。
                if (edits != null || offset != Mp4Box.HEADER_SIZE || length != target.size - offset) return
                val type = ByteBuffer.wrap(target).getInt(4)
                val box = LeafBox(type, ParsableByteArray(target))
                when (type) {
                    Mp4Box.TYPE_mvhd -> movieHeader = box
                    Mp4Box.TYPE_ftyp -> {
                        // 主品牌和兼容品牌之间的四个字节是 minor_version。
                        val bytes = ByteBuffer.wrap(target)
                        quickTime = (offset..target.size - 4 step 4).any {
                            it != offset + 4 && bytes.getInt(it) == Sniffer.BRAND_QUICKTIME
                        }
                    }
                    else -> tracks.lastOrNull()?.let { track ->
                        track.add(box)
                        movieHeader?.let { track.preparePreroll(it, quickTime == true) }
                    }
                }
            }
        }
    }

    fun finish(): Map<String, AudioEdit> {
        edits?.let { return it }
        val header = movieHeader
        val audio = tracks.filter { it.audio }
        val result = buildMap {
            if (header != null) for (boxes in audio) {
                if (audio.size == 1 && boxes.trak.getContainerBoxOfType(Mp4Box.TYPE_edts) == null) continue
                val track = boxes.parsed
                    ?: BoxParser.parseTrak(boxes.trak, header, C.TIME_UNSET, null, false, quickTime == true)
                    ?: continue
                val durations = track.editListDurations
                val mediaTimes = track.editListMediaTimes
                var endTicks = 0L
                val emptyEditsUs = buildList {
                    if (durations != null && mediaTimes != null) {
                        for (i in 0 until durations.length()) {
                            val startTicks = endTicks
                            endTicks += durations[i]
                            if (mediaTimes[i] == -1L && durations[i] > 0) {
                                // 累计电影时基后一次换算，与 BoxParser 的展示时间一致。
                                val from = Util.scaleLargeTimestamp(startTicks, 1_000_000L, track.movieTimescale)
                                val to = Util.scaleLargeTimestamp(endTicks, 1_000_000L, track.movieTimescale)
                                add(from until to)
                            }
                        }
                    }
                }
                val endUs = endTicks.takeIf { it > 0 }?.let {
                    Util.scaleLargeTimestamp(it, 1_000_000L, track.movieTimescale)
                }
                // 不可折叠的编辑已由提取器修改 PTS，此时此轨不会给出额外延迟。
                val delay = boxes.rawDelay ?: if (audio.size > 1) {
                    val info = GaplessInfoHolder()
                    BoxParser.parseStbl(track, boxes.samples, info, false)
                    info.encoderDelay.coerceAtLeast(0)
                } else null
                put(track.id.toString(), AudioEdit(delay, endUs, emptyEditsUs))
            }
        }
        tracks.clear()
        movieHeader = null
        edits = result
        return result
    }

    private class TrackBoxes {
        val trak = ContainerBox(Mp4Box.TYPE_trak, 0)
        private val media = ContainerBox(Mp4Box.TYPE_mdia, 0).also(trak::add)
        private val info = ContainerBox(Mp4Box.TYPE_minf, 0).also(media::add)
        val samples = ContainerBox(Mp4Box.TYPE_stbl, 0).also(info::add)
        val audio get() = media.getLeafBoxOfType(Mp4Box.TYPE_hdlr)?.data?.data?.let {
            it.size >= 20 && ByteBuffer.wrap(it).getInt(16) == 0x736f756e // soun
        } == true

        var parsed: Track? = null
            private set
        var rawDelay: Int? = null
            private set

        /**
         * 长裁切时，BoxParser 会从第一个相交包开始，连 AAC 重叠窗所需的前一包也会丢掉。
         * 对单段 AAC（可带尾部空编辑），先保存原始时序，再仅在音频提取器的私有缓冲区中
         * 使用 Media3 的零时长恒等编辑。PCM 窗口按原始编辑裁切。视频轨、复杂剪辑不变。
         */
        fun preparePreroll(header: LeafBox, quickTime: Boolean) {
            if (parsed != null || !audio || trak.getLeafBoxOfType(Mp4Box.TYPE_tkhd) == null ||
                media.getLeafBoxOfType(Mp4Box.TYPE_mdhd) == null ||
                samples.getLeafBoxOfType(Mp4Box.TYPE_stsd) == null
            ) return
            val list = trak.getContainerBoxOfType(Mp4Box.TYPE_edts)?.getLeafBoxOfType(Mp4Box.TYPE_elst) ?: return
            val track = BoxParser.parseTrak(trak, header, C.TIME_UNSET, null, false, quickTime) ?: return
            parsed = track
            val times = track.editListMediaTimes ?: return
            val durations = track.editListDurations ?: return
            if (track.format.sampleMimeType != MimeTypes.AUDIO_AAC ||
                track.timescale != track.format.sampleRate.toLong() ||
                times.length() !in 1..2 || times[0] !in 1L..4096L || durations[0] <= 0 ||
                (times.length() == 2 && times[1] != -1L)
            ) return
            val data = ByteBuffer.wrap(list.data.data)
            val version = data.get(8).toInt()
            if (version !in 0..1) return
            rawDelay = times[0].toInt()
            data.putInt(12, 1)
            data.putLong(16, 0L)
            if (version == 1) data.putLong(24, 0L)
        }

        fun add(box: LeafBox) {
            when (box.type) {
                Mp4Box.TYPE_tkhd -> trak.add(box)
                Mp4Box.TYPE_elst -> trak.add(ContainerBox(Mp4Box.TYPE_edts, 0).apply { add(box) })
                Mp4Box.TYPE_mdhd, Mp4Box.TYPE_hdlr -> media.add(box)
                Mp4Box.TYPE_stsd, Mp4Box.TYPE_stsz, Mp4Box.TYPE_stz2, Mp4Box.TYPE_stco, Mp4Box.TYPE_co64,
                Mp4Box.TYPE_stsc, Mp4Box.TYPE_stts, Mp4Box.TYPE_stss, Mp4Box.TYPE_ctts -> samples.add(box)
            }
        }
    }
}
