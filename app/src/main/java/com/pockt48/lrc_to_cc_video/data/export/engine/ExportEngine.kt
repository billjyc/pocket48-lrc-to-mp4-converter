package com.pockt48.lrc_to_cc_video.data.export.engine

import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import java.io.File

/**
 * 导出管线中「渲染 + 编码 + 封装」的可切换实现。
 * 调用方只依赖本接口；Media3 相关类型不得越过此边界。
 */
internal interface ExportEngine {
    /**
     * 将 [plan] 渲染并编码为 [file]。
     * 实现必须响应协程取消并删除未完成的输出文件。
     */
    suspend fun encode(
        file: File,
        plan: ExportPlan,
        images: BackgroundImageFiles?,
        onProgress: (Int) -> Unit,
    )
}
