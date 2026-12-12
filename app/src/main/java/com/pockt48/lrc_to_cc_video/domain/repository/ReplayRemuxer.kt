package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.RemuxResult
import java.io.File

/**
 * 直播回放的无重编码封装（remux）契约。
 *
 * 输入是本地 HLS 分片拼接后的 MPEG-TS（或已可 seek 的 MP4），输出是标准可 seek 的 MP4。
 * 实现方必须保证：不重新编码视频、不改变音画同步、不发布未通过校验的产物、
 * 失败或取消时清理临时文件、协作式响应取消。
 */
internal interface ReplayRemuxer {
    /** 引擎标识，用于日志、诊断与验收报告。 */
    val engineName: String

    /**
     * 把 [source] 无重编码封装为 [target]。
     *
     * @param onProgress 进度回调，可能在任意后台线程被调用；实现保证时间轴单调不回退。
     * @throws com.pockt48.lrc_to_cc_video.domain.model.RemuxException 源或输出不满足要求。
     */
    suspend fun remux(
        source: File,
        target: File,
        onProgress: (RemuxProgress) -> Unit = {},
    ): RemuxResult
}
