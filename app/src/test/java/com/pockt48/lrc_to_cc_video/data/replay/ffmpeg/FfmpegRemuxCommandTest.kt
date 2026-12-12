package com.pockt48.lrc_to_cc_video.data.replay.ffmpeg

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FfmpegRemuxCommandTest {

    @Test
    fun `remux command copies streams without any encoder`() {
        val arguments = FfmpegRemuxCommand.build(File("/tmp/in.ts"), File("/tmp/out.mp4"))

        val copyIndex = arguments.indexOf("-c")
        assertTrue("必须显式指定 -c copy", copyIndex >= 0)
        assertEquals("copy", arguments[copyIndex + 1])
        val forbidden = listOf("libx264", "libx265", "aac", "h264_mediacodec", "libmp3lame")
        forbidden.forEach { encoder ->
            assertTrue("不得出现编码器 $encoder：$arguments", encoder !in arguments)
        }
        assertTrue("不得出现 -vn/-an 之类的轨道丢弃参数", arguments.none { it == "-vn" || it == "-an" })
        assertTrue("不得设置码率/CRF", arguments.none { it.startsWith("-b:") || it == "-crf" })
    }

    @Test
    fun `remux command maps first video and optional first audio only`() {
        val arguments = FfmpegRemuxCommand.build(File("/tmp/in.ts"), File("/tmp/out.mp4"))

        val maps = arguments.withIndex()
            .filter { it.value == "-map" }
            .map { arguments[it.index + 1] }
        assertEquals(listOf("0:v:0", "0:a:0?"), maps)
    }

    @Test
    fun `remux command keeps paths verbatim for spaces and chinese characters`() {
        val source = File("/tmp/幕刻 样本/joined 直播.ts")
        val output = File("/tmp/幕刻 样本/joined 直播.mp4")

        val arguments = FfmpegRemuxCommand.build(source, output)

        assertTrue(arguments.contains(source.absolutePath))
        assertTrue(arguments.contains(output.absolutePath))
        assertTrue("路径必须是独立参数，不能带引号", arguments.none { it.startsWith("\"") })
    }

    @Test
    fun `remux command enables faststart and mp4 muxer`() {
        val arguments = FfmpegRemuxCommand.build(File("/tmp/in.ts"), File("/tmp/out.mp4"))

        assertEquals("+faststart", arguments[arguments.indexOf("-movflags") + 1])
        assertEquals("mp4", arguments[arguments.indexOf("-f") + 1])
        assertTrue("必须允许覆盖临时文件", arguments.contains("-y"))
    }
}
