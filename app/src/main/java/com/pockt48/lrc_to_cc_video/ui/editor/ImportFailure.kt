package com.pockt48.lrc_to_cc_video.ui.editor

import java.io.FileNotFoundException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** 把导入链路上的异常转换成可读的中文提示，避免把英文原始异常抛给用户。 */
internal object ImportFailure {
    fun message(error: Throwable): String = when (error) {
        is UnknownHostException, is ConnectException, is SocketTimeoutException, is SSLException ->
            "无法连接到链接，请检查网络后重试"
        is FileNotFoundException -> "找不到该文件，请重新选择"
        is SecurityException -> "没有读取该文件的权限"
        is IllegalArgumentException -> chineseOr(error, "请输入完整的直播分享链接或 LRC 文件链接")
        is IOException -> chineseOr(error, "读取留言失败，请重试")
        else -> "读取留言失败，请重试"
    }

    /** 底层已给出可读原因时保留细节。 */
    private fun chineseOr(error: Throwable, fallback: String): String {
        val message = error.message
        return if (message != null && message.any { it.code in 0x4E00..0x9FFF }) message else fallback
    }
}
