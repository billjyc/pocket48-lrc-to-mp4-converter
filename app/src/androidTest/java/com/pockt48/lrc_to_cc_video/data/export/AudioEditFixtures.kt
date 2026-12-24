package com.pockt48.lrc_to_cc_video.data.export

import java.nio.ByteBuffer

/** 仅处理测试 assets 里的两份小型 MP4。所有改动都在内存副本的索引上，保留原 mdat 及其绝对偏移。 */
internal object AudioEditFixtures {
    fun trimmedAudio(bytes: ByteArray): ByteArray {
        val file = Box(bytes)
        val track = file.audioTrack()
        // 有效音轨截止于 2069 + 1.95 × 44100 = 88064 采样帧，之后仍有原始非静音 AAC。
        track.editAudio(durationMs = 1_950, delayFrames = 2_069)
        return bytes
    }

    fun longTrim(bytes: ByteArray): ByteArray {
        Box(bytes).audioTrack().editAudio(durationMs = 1_000, delayFrames = 2_069)
        return bytes
    }

    fun emptySecondEdit(bytes: ByteArray): ByteArray {
        val file = Box(bytes)
        val movie = file.movie()
        val track = file.audioTrack()
        val edits = track.child("edts")
        val list = edits.child("elst")
        check(list.size == 28 && list.int(12) == 1)
        list.put(12, 2)
        list.put(16, 1_000)
        val empty = ByteBuffer.allocate(12).putInt(1_000).putInt(-1).putInt(0x00010000).array()
        val index = list.start + list.size
        val end = movie.start + movie.size
        for (box in listOf(movie, track, edits, list)) box.put(0, box.size + empty.size)
        val expanded = bytes.copyOfRange(movie.start, index) + empty + bytes.copyOfRange(index, end)
        movie.put(0, movie.size)
        movie.put(4, 0x66726565) // 旧 moov 变成等长 free，不移动 mdat。
        return bytes + expanded
    }

    fun secondAudioTrack(bytes: ByteArray): ByteArray {
        val file = Box(bytes)
        val moov = file.movie()
        val track = file.audioTrack()
        val duplicate = track.copy()
        val header = duplicate.child("tkhd")
        header.put(20, 3) // track_ID。原片的主音轨为 2。
        header.put(8, 0) // 第二轨默认禁用，主轨仍为默认选择。
        duplicate.editAudio(durationMs = 29_930, delayFrames = 4_095)
        val movieHeader = moov.child("mvhd")
        movieHeader.put(movieHeader.size - 4, 4) // next_track_ID
        // 把扩展后的 moov 放到文件末尾，旧位置改为 free。两条音轨共享原有 AAC 样本。
        val expanded = moov.copy().bytes + duplicate.bytes
        ByteBuffer.wrap(expanded).putInt(0, expanded.size)
        moov.put(4, 0x66726565) // free
        return bytes + expanded
    }

    /** 两份固定素材都使用 32 位 box、版本 0 时钟和单项编辑列表。结构变动时直接提示。 */
    private class Box(val bytes: ByteArray, val start: Int = 0, val size: Int = bytes.size) {
        private val data = ByteBuffer.wrap(bytes)

        fun copy() = Box(bytes.copyOfRange(start, start + size))
        fun put(offset: Int, value: Int) {
            require(offset in 0..size - 4)
            data.putInt(start + offset, value)
        }

        fun int(offset: Int): Int {
            require(offset in 0..size - 4)
            return data.getInt(start + offset)
        }

        private fun children(type: String, first: Int = 8): List<Box> {
            val result = mutableListOf<Box>()
            var pos = first
            while (pos < size) {
                val length = int(pos)
                require(length in 8..size - pos)
                if (String(bytes, start + pos + 4, 4, Charsets.US_ASCII) == type) {
                    result += Box(bytes, start + pos, length)
                }
                pos += length
            }
            return result
        }

        fun child(type: String) = children(type).single()

        fun movie() = children("moov", first = 0).single()

        fun audioTrack(): Box {
            val movie = movie()
            check(movie.child("mvhd").int(20) == 1_000)
            return movie.children("trak").single {
                it.child("mdia").child("hdlr").int(16) == 0x736f756e // soun
            }.also { track ->
                check(track.child("tkhd").int(20) == 2)
                check(track.child("mdia").child("mdhd").int(20) == 44_100)
            }
        }

        fun editAudio(durationMs: Int, delayFrames: Int) {
            val edit = child("edts").child("elst")
            check(edit.int(8) == 0 && edit.int(12) == 1 && edit.int(20) == 1_024)
            edit.put(16, durationMs)
            edit.put(20, delayFrames)
            child("tkhd").put(28, durationMs)
        }
    }
}
