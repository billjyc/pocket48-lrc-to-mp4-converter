package com.pockt48.lrc_to_cc_video.data.video

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Mp4PresentationDurationTest {

    @Test
    fun readsVersion0MovieHeaderPresentationDuration() {
        val file = mp4(
            box("ftyp", byteArrayOf(0x69, 0x73, 0x6f, 0x6d)),
            box("moov", box("mvhd", mvhdV0(timescale = 1000, duration = 240_004))),
        )
        assertEquals(240_004_000L, parse(file))
    }

    @Test
    fun readsVersion1MovieHeaderWith64BitDuration() {
        val file = mp4(
            box("ftyp", byteArrayOf(0x69, 0x73, 0x6f, 0x6d)),
            box("moov", box("mvhd", mvhdV1(timescale = 90_000, duration = 21_600_360))),
        )
        assertEquals(240_004_000L, parse(file))
    }

    @Test
    fun findsMovieHeaderAfterOtherBoxesInsideMoov() {
        val file = mp4(
            box("ftyp", byteArrayOf(0x69, 0x73, 0x6f, 0x6d)),
            box("free", ByteArray(12)),
            box(
                "moov",
                box("trak", ByteArray(24)) + box("mvhd", mvhdV0(timescale = 1000, duration = 1_700)),
            ),
        )
        assertEquals(1_700_000L, parse(file))
    }

    @Test
    fun supportsLargeSizeBoxHeader() {
        val mvhd = box("mvhd", mvhdV0(timescale = 1000, duration = 1_700))
        val moov = box("moov", mvhd, forceLargeSize = true)
        val file = box("ftyp", byteArrayOf(0x69, 0x73, 0x6f, 0x6d)) + moov
        assertEquals(1_700_000L, parse(file))
    }

    @Test
    fun returnsNullWhenMovieHeaderMissingOrUnknown() {
        assertNull(parse(mp4(box("ftyp", ByteArray(8)))))
        assertNull(parse(mp4(box("moov", box("trak", ByteArray(16))))))
        assertNull(
            parse(
                mp4(
                    box(
                        "moov",
                        box("mvhd", mvhdV0(timescale = 1000, duration = 0xffffffffL)),
                    ),
                ),
            ),
        )
        assertNull(
            parse(
                mp4(
                    box(
                        "moov",
                        box("mvhd", mvhdV0(timescale = 0, duration = 1_000)),
                    ),
                ),
            ),
        )
    }

    @Test
    fun returnsNullForTruncatedOrInvalidBoxes() {
        val valid = mp4(box("moov", box("mvhd", mvhdV0(timescale = 1000, duration = 1_700))))
        assertNull(parse(valid.copyOf(valid.size - 4)))
        assertNull(parse(ByteArray(4)))
        // 声明长度超出文件：必须拒绝，不能越界读取。
        val invalid = box("moov", box("mvhd", mvhdV0(timescale = 1000, duration = 1_700)))
        invalid[0] = 0x7f
        assertNull(parse(invalid))
    }

    private fun parse(bytes: ByteArray): Long? = Mp4PresentationDuration.parse(bytes.size.toLong()) { offset, length ->
        if (offset < 0 || length <= 0 || offset + length > bytes.size) return@parse null
        bytes.copyOfRange(offset.toInt(), (offset + length).toInt())
    }

    private fun mp4(vararg boxes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        boxes.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun box(type: String, payload: ByteArray, forceLargeSize: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        if (forceLargeSize) {
            out.write(byteArrayOf(0, 0, 0, 1))
            out.write(type.toByteArray(Charsets.US_ASCII))
            out.write(longBytes(payload.size.toLong() + 16))
        } else {
            out.write(intBytes(payload.size.toLong() + 8))
            out.write(type.toByteArray(Charsets.US_ASCII))
        }
        out.write(payload)
        return out.toByteArray()
    }

    private fun mvhdV0(timescale: Long, duration: Long): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(intBytes(0))
        out.write(intBytes(0))
        out.write(intBytes(0))
        out.write(intBytes(timescale))
        out.write(intBytes(duration))
        return out.toByteArray()
    }

    private fun mvhdV1(timescale: Long, duration: Long): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(intBytes(0x01000000))
        out.write(longBytes(0))
        out.write(longBytes(0))
        out.write(intBytes(timescale))
        out.write(longBytes(duration))
        return out.toByteArray()
    }

    private fun intBytes(value: Long): ByteArray = byteArrayOf(
        (value ushr 24).toByte(),
        (value ushr 16).toByte(),
        (value ushr 8).toByte(),
        value.toByte(),
    )

    private fun longBytes(value: Long): ByteArray = intBytes(value ushr 32) + intBytes(value and 0xffffffffL)
}
