package com.pockt48.lrc_to_cc_video.data.lrc

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.LineError
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import java.io.InputStream
import java.nio.ByteBuffer

internal object Lrc {
    private val stamp = Regex("""\[([0-9]{1,4}):(?:(\d{2}):)?(\d{2})(?:\.(\d{1,3}))?]""")
    private val timestampPrefix = Regex("""^\[\d+:""")
    private val metadata = Regex("""\[[a-zA-Z]+:[^\]]*]""")
    const val MAX_BYTES = 8 * 1024 * 1024

    fun read(input: InputStream): LrcDocument = input.use {
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = it.read(buffer)
            if (count < 0) break
            require(bytes.size() + count <= MAX_BYTES) { "LRC 文件超过 8 MB" }
            bytes.write(buffer, 0, count)
        }
        val text = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
        } catch (_: java.nio.charset.CharacterCodingException) {
            throw IllegalArgumentException("文件不是有效的 UTF-8 文本")
        }
        parse(text)
    }

    fun parse(text: String): LrcDocument {
        val comments = mutableListOf<Comment>()
        val errors = mutableListOf<LineError>()
        text.removePrefix("\uFEFF").lineSequence().forEachIndexed { index, raw ->
            val line = raw.trimStart()
            if (line.isBlank() || metadata.matches(line.trimEnd())) return@forEachIndexed
            var start = 0
            val times = mutableListOf<Long>()
            while (true) {
                val match = stamp.matchAt(line, start) ?: break
                val (first, middle, last, fraction) = match.destructured
                val minutes = middle.ifEmpty { first }.toLong()
                val seconds = last.toLong()
                if (seconds >= 60 || (middle.isNotEmpty() && minutes >= 60)) break
                val hours = if (middle.isEmpty()) 0 else first.toLong()
                val millis = fraction.padEnd(3, '0').toLong()
                times += ((hours * 60 + minutes) * 60 + seconds) * 1000 + millis
                start = match.range.last + 1
            }
            if (times.isEmpty() || timestampPrefix.containsMatchIn(line.substring(start))) {
                errors += LineError(index + 1, "时间戳无效")
                return@forEachIndexed
            }
            val content = line.substring(start)
            val tab = content.indexOf('\t')
            val nickname = if (tab < 0) "" else content.substring(0, tab).trim()
            val message = content.substring(tab + 1).trim()
            if (message.isBlank()) {
                errors += LineError(index + 1, "正文为空")
                return@forEachIndexed
            }
            times.forEach { comments += Comment(it, nickname, message) }
        }
        return LrcDocument(comments.sortedBy { it.timeMs }, errors)
    }
}
