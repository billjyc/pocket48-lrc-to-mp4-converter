package com.pockt48.lrc_to_cc_video.data.export

/**
 * 编码阶段前台准入闸门（P2-01）：
 * 在帧/阶段安全边界调用；true 表示可继续提交新帧，false 表示运行已撤销/取消。
 */
internal interface ExportForegroundGate {
    suspend fun awaitAdmission(): Boolean

    data object Allow : ExportForegroundGate {
        override suspend fun awaitAdmission(): Boolean = true
    }
}
