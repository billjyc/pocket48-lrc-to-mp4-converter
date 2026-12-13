package com.pockt48.lrc_to_cc_video.ui.editor

import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportFailureTest {
    @Test
    fun explainsNetworkFailuresWithoutLeakingTheRawException() {
        val expected = "无法连接到链接，请检查网络后重试"

        assertEquals(expected, ImportFailure.message(UnknownHostException("pocket48.example")))
        assertEquals(expected, ImportFailure.message(ConnectException("Failed to connect to /127.0.0.1:1")))
        assertEquals(expected, ImportFailure.message(SocketTimeoutException("timeout")))
    }

    @Test
    fun replacesEnglishStreamErrorsWithAReadableMessage() {
        assertEquals(
            "读取留言失败，请重试",
            ImportFailure.message(IOException("unexpected end of stream on http://127.0.0.1:8234/")),
        )
    }

    @Test
    fun keepsChineseCausesReportedByTheImportPipeline() {
        assertEquals("服务器返回 500", ImportFailure.message(IOException("服务器返回 500")))
        assertEquals(
            "请输入完整的直播分享链接或 LRC 文件链接",
            ImportFailure.message(IllegalArgumentException("请输入完整的直播分享链接或 LRC 文件链接")),
        )
    }

    @Test
    fun coversFilesPermissionsAndUnknownFailures() {
        assertEquals("找不到该文件，请重新选择", ImportFailure.message(FileNotFoundException("content://missing")))
        assertEquals("没有读取该文件的权限", ImportFailure.message(SecurityException("denied")))
        assertEquals("读取留言失败，请重试", ImportFailure.message(IllegalStateException("boom")))
    }
}
